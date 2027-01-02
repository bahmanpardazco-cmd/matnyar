package app.matnyar.audio

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/** The rate every speech model here works with. */
const val SAMPLE_RATE = 16_000

/** Takes mono samples (-1..1) as they come; the array is reused after the call. */
fun interface Sink {
    fun push(samples: FloatArray, count: Int)
}

/**
 * Converts a stream to [SAMPLE_RATE]. A windowed-sinc filter removes what the lower rate cannot
 * carry; plain averaging would fold hiss and "s" sounds back into the speech.
 */
class Resampler(inputRate: Int, private val next: Sink) : Sink {
    private val common = greatestCommonDivisor(inputRate, SAMPLE_RATE)
    private val up = SAMPLE_RATE / common
    private val down = inputRate / common
    private val cutoff = minOf(1.0, SAMPLE_RATE.toDouble() / inputRate) * 0.97
    private val half = ceil(ZERO_CROSSINGS / cutoff).toInt()
    private val taps = 2 * half

    /** One set of weights for every position an output sample can have between two input samples. */
    private val weights = Array(if (up == down) 0 else up) { phase ->
        val w = DoubleArray(taps) { k ->
            val x = k - half + 1 - phase.toDouble() / up
            val inside = x * cutoff / ZERO_CROSSINGS
            if (inside <= -1 || inside >= 1) 0.0 else sinc(x * cutoff) * (0.5 + 0.5 * cos(PI * inside))
        }
        val sum = w.sum()
        FloatArray(taps) { (w[it] / sum).toFloat() }
    }

    // Every sample is stored twice, so that the newest ones always lie next to each other.
    private val history = FloatArray(2 * taps)
    private var at = 0
    private var phase = 0
    private var missing = half + 1 // input samples still needed for the next output sample
    private val out = FloatArray(4096)
    private var ready = 0

    override fun push(samples: FloatArray, count: Int) {
        if (up == down) return next.push(samples, count)
        for (i in 0 until count) push(samples[i])
        flush()
    }

    /** Hands out the last samples, which were still waiting for what comes after them. */
    fun finish() {
        if (up == down) return
        repeat(half) { push(0f) }
        flush()
    }

    private fun push(x: Float) {
        history[at] = x
        history[at + taps] = x
        at = (at + 1) % taps
        missing--
        while (missing <= 0) {
            val w = weights[phase]
            var sum = 0f
            for (k in 0 until taps) sum += history[at + k] * w[k]
            out[ready++] = sum
            if (ready == out.size) flush()
            phase += down
            missing += phase / up
            phase %= up
        }
    }

    private fun flush() {
        if (ready > 0) next.push(out, ready)
        ready = 0
    }

    private companion object {
        const val ZERO_CROSSINGS = 12
        fun sinc(x: Double) = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)
        tailrec fun greatestCommonDivisor(a: Int, b: Int): Int = if (b == 0) a else greatestCommonDivisor(b, a % b)
    }
}
