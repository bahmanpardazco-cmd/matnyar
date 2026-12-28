package app.matnyar

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class AudioChunksTest {
    private fun pcmFile(samples: ShortArray): File = File.createTempFile("test", ".pcm").apply {
        deleteOnExit()
        writeBytes(toWav(samples).copyOfRange(44, 44 + samples.size * 2))
    }

    @Test fun chunksCoverAllAudioInOrder() {
        val input = ShortArray(SAMPLE_RATE * 45 + 123) { (it % 30_000).toShort() }
        val output = ArrayList<Short>()
        var last = 0
        forEachChunk(pcmFile(input), 20) { chunk, start, percent ->
            assertEquals(output.size.toLong(), start)
            assertTrue(chunk.size <= 20 * SAMPLE_RATE)
            output.addAll(chunk.asList())
            last = percent
        }
        assertArrayEquals(input, output.toShortArray())
        assertEquals(100, last)
    }

    @Test fun readsOnlyTheRequestedRange() {
        val input = ShortArray(SAMPLE_RATE * 5) { it.toShort() }
        val output = ArrayList<Short>()
        forEachChunk(pcmFile(input), 20, 1_000, 3_000) { chunk, _, _ -> output.addAll(chunk.asList()) }
        assertArrayEquals(input.copyOfRange(1_000, 3_000), output.toShortArray())
    }

    @Test fun cutsInsideThePauseEvenWithBackgroundNoise() {
        val pause = 17 * SAMPLE_RATE until 17 * SAMPLE_RATE + SAMPLE_RATE / 2
        val window = ShortArray(20 * SAMPLE_RATE) {
            val level = if (it in pause) 800 else 8_000
            (if (it % 2 == 0) level else -level).toShort()
        }
        assertTrue(findCutPoint(window, SAMPLE_RATE) in pause)
    }

    @Test fun emptyAudioGivesNoChunks() {
        forEachChunk(pcmFile(ShortArray(0)), 20) { _, _, _ -> throw AssertionError("unexpected chunk") }
    }

    @Test fun resamplerKeepsLengthAndLevel() {
        for (rate in listOf(8_000, 16_000, 22_050, 44_100, 48_000)) {
            val out = ArrayList<Float>()
            val r = Resampler(rate) { out.add(it) }
            repeat(rate) { r.push(0.5f) }
            assertTrue("$rate -> ${out.size}", abs(out.size - SAMPLE_RATE) <= 3)
            assertTrue(out.all { abs(it - 0.5f) < 1e-3f })
        }
    }
}
