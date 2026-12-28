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

/** Decodes any audio format the phone supports to raw 16 kHz, 16-bit mono PCM in [out]. */
fun decodeToPcm(context: Context, uri: Uri, out: File, checkCancelled: () -> Unit) {
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null
    try {
        extractor.setDataSource(context, uri, null)
        val track = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: throw IOException("در این فایل صدایی پیدا نشد")
        extractor.selectTrack(track)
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
                        if (n < 0) {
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
                        pushMono(data.slice().order(ByteOrder.nativeOrder()), f, resampler!!)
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

private fun pushMono(data: ByteBuffer, format: MediaFormat, resampler: Resampler) {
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
    repeat(frames) {
        var sum = 0f
        repeat(channels) { sum += next() }
        resampler.push(sum / channels)
    }
}
