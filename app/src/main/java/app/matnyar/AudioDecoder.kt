package app.matnyar

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The frames of a buffer starting at [timeUs] that lie inside [part] (microseconds). */
fun framesInside(part: LongRange, timeUs: Long, frames: Int, rate: Int): IntRange {
    fun frameAt(us: Long) = ((us - timeUs) * rate / 1_000_000).coerceIn(0, frames.toLong()).toInt()
    // Compare first: an open end is Long.MAX_VALUE and would overflow in frameAt.
    val end = if (part.last - timeUs > frames * 1_000_000L / rate) frames else frameAt(part.last)
    return frameAt(part.first) until end
}

/**
 * Decodes any audio format the phone supports to raw 16 kHz, 16-bit mono PCM in [out].
 * Only the [part] of the recording given in microseconds is kept.
 */
fun decodeToPcm(context: Context, uri: Uri, part: LongRange, out: File, checkCancelled: () -> Unit) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw IOException("در این فایل صدایی پیدا نشد")
        extractor.selectTrack(track)
        if (part.first > 0) extractor.seekTo(part.first, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val inputFormat = extractor.getTrackFormat(track)
        val decoder = MediaCodec.createDecoderByType(inputFormat.getString(MediaFormat.KEY_MIME)!!)
        codec = decoder
        decoder.configure(inputFormat, null, null, 0)
        decoder.start()

        DataOutputStream(out.outputStream().buffered(1 shl 16)).use { stream ->
            val write = { v: Float ->
                val s = (v * 32767f).toInt().coerceIn(-32768, 32767)
                stream.write(s and 0xff)
                stream.write((s shr 8) and 0xff)
            }
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var format: MediaFormat? = null
            var resampler: Resampler? = null
            while (true) {
                checkCancelled()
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
                    format = null
                } else if (o >= 0) {
                    if (info.size > 0) {
                        val f = format ?: decoder.outputFormat.also {
                            format = it
                            resampler = Resampler(it.getInteger(MediaFormat.KEY_SAMPLE_RATE), write)
                        }
                        val data = decoder.getOutputBuffer(o)!!
                        // Through Buffer: ByteBuffer's own overloads are missing on older Android.
                        val range: Buffer = data
                        range.position(info.offset)
                        range.limit(info.offset + info.size)
                        pushMono(data.slice().order(ByteOrder.nativeOrder()), f, resampler!!, part, info.presentationTimeUs)
                    }
                    decoder.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        }
    } finally {
        codec?.release()
        extractor.release()
    }
}

private fun pushMono(data: ByteBuffer, format: MediaFormat, resampler: Resampler, part: LongRange, timeUs: Long) {
    val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING))
        format.getInteger(MediaFormat.KEY_PCM_ENCODING) else AudioFormat.ENCODING_PCM_16BIT
    val next: () -> Float
    val frames: Int
    when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> {
            frames = data.remaining() / 2 / channels
            next = { data.short / 32768f }
        }
        AudioFormat.ENCODING_PCM_FLOAT -> {
            frames = data.remaining() / 4 / channels
            next = { data.float }
        }
        else -> throw IOException("قالب صدای این فایل پشتیبانی نمی‌شود")
    }
    val wanted = framesInside(part, timeUs, frames, format.getInteger(MediaFormat.KEY_SAMPLE_RATE))
    for (i in 0..wanted.last) {
        var sum = 0f
        repeat(channels) { sum += next() }
        if (i >= wanted.first) resampler.push(sum / channels)
    }
}
