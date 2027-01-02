package app.matnyar.audio

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioTest {
    private fun tone(rate: Int, hertz: Int, seconds: Int = 1, level: Float = 0.5f) =
        FloatArray(rate * seconds) { (level * sin(2 * PI * hertz * it / rate)).toFloat() }

    private fun loudness(x: FloatArray) = sqrt(x.sumOf { it.toDouble() * it } / x.size).toFloat()

    private fun resampled(input: FloatArray, rate: Int): FloatArray {
        val out = ArrayList<Float>()
        val resampler = Resampler(rate) { samples, count -> for (i in 0 until count) out.add(samples[i]) }
        // In uneven pieces, as a decoder delivers them.
        for (piece in input.toList().chunked(1_153)) resampler.push(piece.toFloatArray(), piece.size)
        resampler.finish()
        return out.toFloatArray()
    }

    private fun pcm(samples: ShortArray) = Pcm(
        File.createTempFile("test", ".pcm").apply {
            deleteOnExit()
            writeBytes(toWav(samples).copyOfRange(44, 44 + samples.size * 2))
        },
    )

    @Test fun resamplerKeepsLengthAndSpeech() {
        for (rate in listOf(8_000, 11_025, 16_000, 22_050, 44_100, 48_000, 96_000)) {
            val out = resampled(tone(rate, 1_000), rate)
            assertTrue("$rate: ${out.size}", abs(out.size - SAMPLE_RATE) <= 2)
            assertEquals("$rate", 0.5f / sqrt(2f), loudness(out.copyOfRange(1_000, 15_000)), 0.01f)
        }
    }

    @Test fun resamplerDropsSoundsTheNewRateCannotCarry() {
        // Without the filter a 12 kHz hiss would come back as a 4 kHz whistle on top of the speech.
        assertTrue(loudness(resampled(tone(48_000, 12_000), 48_000)) < 0.005f)
        assertTrue(loudness(resampled(tone(44_100, 11_000), 44_100)) < 0.005f)
    }

    @Test fun writesAndReadsSamples() {
        val file = File.createTempFile("test", ".pcm").apply { deleteOnExit() }
        PcmWriter(file).use {
            it.push(floatArrayOf(0f, 0.5f, -0.5f, 2f), 3)
            it.push(floatArrayOf(2f, -2f), 2) // louder than possible: clipped, not wrapped around
            assertEquals(5, it.size)
        }
        Pcm(file).use {
            assertArrayEquals(shortArrayOf(0, 16384, -16383, 32767, -32768), it.read(0, 100))
            assertArrayEquals(shortArrayOf(16384, -16383), it.read(1, 3))
            assertArrayEquals(floatArrayOf(0.5f, -0.5f), it.readFloats(1, 3), 1e-3f)
        }
    }

    @Test fun piecesCoverEverythingInOrder() {
        val samples = ShortArray(SAMPLE_RATE * 45 + 123) { (it % 30_000).toShort() }
        pcm(samples).use {
            var from = 0L
            while (from < it.size) {
                val cut = it.cut(from, it.size, 20)
                assertTrue(cut > from && cut - from <= 20 * SAMPLE_RATE)
                from = cut
            }
            assertEquals(samples.size.toLong(), from)
            assertEquals(3_000, it.cut(1_000, 3_000, 20))
        }
    }

    @Test fun cutsInsideThePauseEvenWithBackgroundNoise() {
        val pause = 17 * SAMPLE_RATE until 17 * SAMPLE_RATE + SAMPLE_RATE / 2
        val window = ShortArray(20 * SAMPLE_RATE) {
            val level = if (it in pause) 800 else 8_000
            (if (it % 2 == 0) level else -level).toShort()
        }
        assertTrue(findCutPoint(window) in pause)
    }

    @Test fun liftsQuietVoicesOnly() {
        fun samples(level: Float) = tone(SAMPLE_RATE, 300, 3, level).map { (it * 32767).toInt().toShort() }.toShortArray()
        val loud = samples(0.3f)
        assertSame(loud, lifted(loud))
        val quiet = lifted(samples(0.01f))
        assertTrue(quiet.maxOf { abs(it.toInt()) } > 0.09f * 32767)
        val mixed = loud + samples(0.01f)
        val result = lifted(mixed)
        assertEquals(mixed.size, result.size)
        assertArrayEquals(loud.copyOf(2 * SAMPLE_RATE), result.copyOf(2 * SAMPLE_RATE))
        assertEquals(0, lifted(ShortArray(0)).size)
        assertArrayEquals(ShortArray(5_000), lifted(ShortArray(5_000)))
    }

    @Test fun keepsOnlyTheChosenPart() {
        val open = WHOLE.last
        assertEquals(0 until 1000, framesInside(0L..open, 0, 1000, 1000))
        assertEquals(0 until 1000, framesInside(0L..open, 5_000_000, 1000, 1000))
        assertEquals(500 until 1000, framesInside(1_500_000L..open, 1_000_000, 1000, 1000))
        assertEquals(0 until 250, framesInside(0L..1_250_000L, 1_000_000, 1000, 1000))
        assertEquals(20 until 1000, framesInside(0L..open, -20_000, 1000, 1000))
        assertEquals(0, framesInside(3_000_000L..open, 0, 1000, 1000).count())
        assertEquals(0, framesInside(0L..1_000_000L, 2_000_000, 1000, 1000).count())
    }
}
