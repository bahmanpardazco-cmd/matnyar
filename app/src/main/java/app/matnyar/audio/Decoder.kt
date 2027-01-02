package app.matnyar.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File
import java.io.IOException
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** All of a recording, in microseconds. */
val WHOLE = 0..Long.MAX_VALUE / 2

/** Length of a recording in seconds, 0 when the phone cannot tell. */
fun lengthOf(context: Context, uri: Uri): Float {
    val reader = MediaMetadataRetriever()
    return try {
        reader.setDataSource(context, uri)
        (reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) / 1000f
    } catch (e: RuntimeException) {
        0f
    } finally {
        reader.release()
    }
}

/** Writes the [part] of a recording to [out] as raw samples. [onSeconds] tells how much is done. */
fun decodeToPcm(context: Context, uri: Uri, part: LongRange, out: File, check: () -> Unit, onSeconds: (Float) -> Unit) {
    PcmWriter(out).use { writer ->
        var resampler: Resampler? = null
        decode(context, uri, part, check) { rate ->
            resampler?.finish()
            Resampler(rate) { samples, count ->
                writer.push(samples, count)
                onSeconds(writer.size.toFloat() / SAMPLE_RATE)
            }.also { resampler = it }
        }
        resampler?.finish()
    }
}

/** How loud a recording is over time: hands out one value (0..1) for every [BAR_SECONDS]. */
fun measure(context: Context, uri: Uri, check: () -> Unit, onBar: (Float) -> Unit) = decode(context, uri, WHOLE, check) { rate ->
    val wanted = (rate * BAR_SECONDS).toInt()
    var sum = 0.0
    var n = 0
    Sink { samples, count ->
        for (i in 0 until count) {
            sum += samples[i] * samples[i]
            if (++n == wanted) {
                onBar(sqrt(sum / n).toFloat())
                sum = 0.0
                n = 0
            }
        }
    }
}

const val BAR_SECONDS = 0.1f

/**
 * Decodes the [part] (in microseconds) of any recording the phone can play. [open] gets the sample
 * rate and returns where the samples go; it is called again should the rate change on the way.
 */
private fun decode(context: Context, uri: Uri, part: LongRange, check: () -> Unit, open: (rate: Int) -> Sink) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        try {
            extractor.setDataSource(context, uri, null)
        } catch (e: IOException) {
            throw IOException("فایل صوتی باز نشد؛ شاید پاک یا جابه‌جا شده یا قالبش برای این گوشی ناشناخته است.")
        } catch (e: SecurityException) {
            throw IOException("اجازهٔ خواندن این فایل دیگر وجود ندارد؛ فایل را دوباره انتخاب کنید.")
        }
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw IOException("در این فایل صدایی پیدا نشد.")
        extractor.selectTrack(track)
        if (part.first > 0) extractor.seekTo(part.first, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val inputFormat = extractor.getTrackFormat(track)
        val decoder = try {
            MediaCodec.createDecoderByType(inputFormat.getString(MediaFormat.KEY_MIME)!!)
        } catch (e: Exception) {
            throw IOException("این گوشی قالب این فایل را نمی‌شناسد؛ آن را به mp3 یا m4a تبدیل کنید.")
        }
        codec = decoder
        decoder.configure(inputFormat, null, null, 0)
        decoder.start()

        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var reader: Reader? = null
        while (true) {
            check()
            if (!inputDone) {
                val i = decoder.dequeueInputBuffer(10_000)
                if (i >= 0) {
                    val n = extractor.readSampleData(decoder.getInputBuffer(i)!!, 0)
                    if (n < 0 || extractor.sampleTime > part.last) {
                        decoder.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(i, 0, n, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val o = decoder.dequeueOutputBuffer(info, 10_000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                // The decoder's real output rate can differ from the file header (e.g. HE-AAC).
                reader = null
            } else if (o >= 0) {
                if (info.size > 0) {
                    val current = reader ?: decoder.outputFormat.let { f ->
                        Reader(f, open(f.getInteger(MediaFormat.KEY_SAMPLE_RATE)))
                    }.also { reader = it }
                    val data = decoder.getOutputBuffer(o)!!
                    // Through Buffer: ByteBuffer's own overloads are missing on older Android.
                    val range: Buffer = data
                    range.position(info.offset)
                    range.limit(info.offset + info.size)
                    current.push(data.slice().order(ByteOrder.nativeOrder()), part, info.presentationTimeUs)
                }
                decoder.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
    } finally {
        codec?.release()
        extractor.release()
    }
}

/** The frames of a buffer starting at [timeUs] that lie inside [part] (microseconds). */
fun framesInside(part: LongRange, timeUs: Long, frames: Int, rate: Int): IntRange {
    fun frameAt(us: Long) = ((us - timeUs) * rate / 1_000_000).coerceIn(0, frames.toLong()).toInt()
    // Compare first: an open end is so large that it would overflow in frameAt.
    val end = if (part.last - timeUs > frames * 1_000_000L / rate) frames else frameAt(part.last)
    return frameAt(part.first) until end
}

/** Turns decoded buffers of one format into mono samples. */
private class Reader(format: MediaFormat, private val sink: Sink) {
    private val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
    private val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    private val encoding =
        if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        else AudioFormat.ENCODING_PCM_16BIT
    private val bytes = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_16BIT -> 2
        PCM_24BIT -> 3
        PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
        else -> throw IOException("قالب صدای این فایل پشتیبانی نمی‌شود.")
    }
    private var shorts = ShortArray(0)
    private var mono = FloatArray(0)

    fun push(data: ByteBuffer, part: LongRange, timeUs: Long) {
        val frames = data.remaining() / bytes / channels
        val wanted = framesInside(part, timeUs, frames, rate)
        if (wanted.isEmpty()) return
        if (mono.size < frames) mono = FloatArray(frames)
        if (encoding == AudioFormat.ENCODING_PCM_16BIT) { // nearly always: read in one go
            if (shorts.size < frames * channels) shorts = ShortArray(frames * channels)
            data.asShortBuffer().get(shorts, 0, frames * channels)
        }
        for ((n, frame) in wanted.withIndex()) {
            var sum = 0f
            for (i in frame * channels until (frame + 1) * channels) sum += sample(data, i)
            mono[n] = sum / channels
        }
        sink.push(mono, wanted.last - wanted.first + 1)
    }

    private fun sample(data: ByteBuffer, i: Int): Float = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> shorts[i] / 32768f
        AudioFormat.ENCODING_PCM_FLOAT -> data.getFloat(i * 4)
        PCM_32BIT -> data.getInt(i * 4) / 2147483648f
        PCM_24BIT -> ((data.get(i * 3 + 2).toInt() shl 16) or (data.get(i * 3 + 1).toInt() and 0xff shl 8) or
            (data.get(i * 3).toInt() and 0xff)) / 8388608f
        else -> ((data.get(i).toInt() and 0xff) - 128) / 128f
    }

    private companion object {
        // Named in AudioFormat only since Android 12.
        const val PCM_24BIT = 21
        const val PCM_32BIT = 22
    }
}
