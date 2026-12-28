package app.matnyar

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

const val SAMPLE_RATE = 16_000

/**
 * Picks where to end the current piece of audio. The next piece starts at the
 * returned index, so a cut in the middle of a word damages that word.
 *
 * @param window 16-bit mono samples, as long as the engine accepts at once
 * @return an index in 1..window.size
 */
fun findCutPoint(window: ShortArray, sampleRate: Int): Int {
    // Compare frames with each other: a fixed silence threshold fails on noisy recordings.
    val frame = sampleRate / 5
    val searchFrom = maxOf(0, window.size - 5 * sampleRate)
    val quietest = (searchFrom..window.size - frame step frame / 2).minByOrNull { start ->
        (start until start + frame).sumOf { abs(window[it].toInt()).toLong() }
    } ?: return window.size
    return quietest + frame / 2
}

/**
 * Reads raw 16-bit mono PCM piece by piece, optionally only samples [from] until [to].
 * [onChunk] gets the samples, the index of the first one, and progress through the file (0..100).
 */
fun forEachChunk(
    pcm: File,
    maxSeconds: Int,
    from: Long = 0,
    to: Long = Long.MAX_VALUE,
    onChunk: (samples: ShortArray, start: Long, percent: Int) -> Unit,
) {
    RandomAccessFile(pcm, "r").use { file ->
        val total = file.length() / 2
        val end = minOf(to, total)
        var offset = from
        while (offset < end) {
            val size = minOf(maxSeconds.toLong() * SAMPLE_RATE, end - offset).toInt()
            val bytes = ByteArray(size * 2)
            file.seek(offset * 2)
            file.readFully(bytes)
            val window = ShortArray(size)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(window)

            val isLast = offset + size == end
            // At least one second per piece, so a bad cut can never stall the loop.
            val cut = if (isLast) size else findCutPoint(window, SAMPLE_RATE).coerceIn(SAMPLE_RATE, size)
            val start = offset
            offset += cut
            onChunk(if (cut == size) window else window.copyOf(cut), start, (offset * 100 / total).toInt())
        }
    }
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

/** Streaming mono resampler to 16 kHz: averages when going down, interpolates when going up. */
class Resampler(inputRate: Int, private val emit: (Float) -> Unit) {
    private val step = inputRate.toDouble() / SAMPLE_RATE
    private var position = 0.0 // up: next output time, relative to the previous input sample
    private var previous = 0f
    private var started = false
    private var room = step // down: input still needed for the current output sample
    private var sum = 0.0

    fun push(x: Float) {
        if (step >= 1.0) {
            var left = 1.0
            while (left >= room) {
                emit(((sum + x * room) / step).toFloat())
                left -= room
                sum = 0.0
                room = step
            }
            sum += x * left
            room -= left
        } else {
            if (started) {
                while (position < 1.0) {
                    emit((previous + (x - previous) * position).toFloat())
                    position += step
                }
                position -= 1.0
            }
            previous = x
            started = true
        }
    }
}
