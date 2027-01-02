package app.matnyar.audio

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

/** A file of raw 16-bit mono samples at [SAMPLE_RATE]. */
class Pcm(file: File) : Closeable {
    private val input = RandomAccessFile(file, "r")
    val size = input.length() / 2
    val seconds get() = size.toFloat() / SAMPLE_RATE

    fun read(from: Long, to: Long): ShortArray {
        val start = from.coerceIn(0, size)
        val bytes = ByteArray(((to.coerceIn(start, size) - start) * 2).toInt())
        input.seek(start * 2)
        input.readFully(bytes)
        return ShortArray(bytes.size / 2).also {
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it)
        }
    }

    /** Like [read], as -1..1 and without a second copy of everything in memory. */
    fun readFloats(from: Long, to: Long): FloatArray {
        val out = FloatArray((to.coerceAtMost(size) - from).toInt())
        var done = 0
        while (done < out.size) {
            val piece = read(from + done, minOf(from + done + 65_536, from + out.size))
            for (i in piece.indices) out[done + i] = piece[i] / 32768f
            done += piece.size
        }
        return out
    }

    /** Where to end a piece that starts at [from] and may be [maxSeconds] long: at the end or a quiet moment. */
    fun cut(from: Long, to: Long, maxSeconds: Int): Long {
        val end = minOf(to, size)
        if (end - from <= maxSeconds.toLong() * SAMPLE_RATE) return end
        // At least one second per piece, so that a bad cut can never stall the work.
        return from + maxOf(findCutPoint(read(from, from + maxSeconds * SAMPLE_RATE)), SAMPLE_RATE)
    }

    override fun close() = input.close()
}

/** Writes samples as they come. */
class PcmWriter(file: File) : Sink, Closeable {
    private val output = file.outputStream().buffered(1 shl 16)
    private var bytes = ByteArray(0)
    var size = 0L
        private set

    override fun push(samples: FloatArray, count: Int) {
        if (bytes.size < count * 2) bytes = ByteArray(count * 2)
        for (i in 0 until count) {
            val s = (samples[i] * 32767f).roundToInt().coerceIn(-32768, 32767)
            bytes[2 * i] = s.toByte()
            bytes[2 * i + 1] = (s shr 8).toByte()
        }
        output.write(bytes, 0, count * 2)
        size += count
    }

    override fun close() = output.close()
}

/**
 * Picks where to end the current piece of audio. The next piece starts at the returned index,
 * so a cut in the middle of a word damages that word.
 *
 * @param window as many samples as the engine accepts at once
 * @return an index in 1..window.size
 */
fun findCutPoint(window: ShortArray): Int {
    // Compare frames with each other: a fixed silence threshold fails on noisy recordings.
    val frame = SAMPLE_RATE / 5
    val searchFrom = maxOf(0, window.size - 5 * SAMPLE_RATE)
    val quietest = (searchFrom..window.size - frame step frame / 2).minByOrNull { start ->
        var sum = 0L
        for (i in start until start + frame) sum += abs(window[i].toInt())
        sum
    } ?: return window.size
    return quietest + frame / 2
}

/** Wraps samples in a WAV file. */
fun toWav(samples: ShortArray): ByteArray {
    val dataSize = samples.size * 2
    val b = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
    b.putInt(16).putShort(1).putShort(1).putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2)
    b.putShort(2).putShort(16).put("data".toByteArray()).putInt(dataSize)
    b.asShortBuffer().put(samples)
    return b.array()
}
