package app.matnyar.audio

import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val TARGET = 0.1f * 32768 // loudness the speech models are used to
private const val MOST = 10f

/**
 * Lifts quiet voices, half a second at a time, and leaves normal ones alone. People far from the
 * microphone are often 20 to 30 dB quieter, which costs the speech model many words.
 */
fun lifted(samples: ShortArray): ShortArray {
    val frame = SAMPLE_RATE / 2
    val count = (samples.size + frame - 1) / frame
    if (count == 0) return samples
    val loud = FloatArray(count) { i ->
        val from = i * frame
        val to = minOf(from + frame, samples.size)
        var sum = 0.0
        for (n in from until to) sum += samples[n].toDouble() * samples[n]
        sqrt(sum / (to - from)).toFloat() + 0.3f
    }
    // The loudest of three neighbours, so that a word's quiet beginning is not blown up on its own.
    val gains = FloatArray(count) { i ->
        (TARGET / maxOf(loud[maxOf(0, i - 1)], loud[i], loud[minOf(count - 1, i + 1)])).coerceIn(1f, MOST)
    }
    if (gains.all { it == 1f }) return samples
    return ShortArray(samples.size) { n ->
        // A gain belongs to the middle of its frame and changes smoothly in between.
        val at = (n.toFloat() / frame - 0.5f).coerceIn(0f, count - 1f)
        val i = at.toInt()
        val gain = gains[i] + (gains[minOf(i + 1, count - 1)] - gains[i]) * (at - i)
        (samples[n] * gain).roundToInt().coerceIn(-32768, 32767).toShort()
    }
}
