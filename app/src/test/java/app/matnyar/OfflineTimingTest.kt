package app.matnyar

import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineTimingTest {
    @Test fun joinsWordPieces() {
        val words = joinTokens(listOf(" مه", "و", " خانم"), listOf(1f, 2f, 3f))
        assertEquals(listOf("مهو", "خانم"), words.map { it.text })
        assertEquals(listOf(1f, 3f), words.map { it.start })
    }

    @Test fun keepsOnlyTheMarkedPart() {
        val open = Long.MAX_VALUE / 2
        assertEquals(0 until 1000, framesInside(0L..open, 0, 1000, 1000))
        assertEquals(0 until 1000, framesInside(0L..open, 5_000_000, 1000, 1000))
        assertEquals(500 until 1000, framesInside(1_500_000L..open, 1_000_000, 1000, 1000))
        assertEquals(0 until 250, framesInside(0L..1_250_000L, 1_000_000, 1000, 1000))
        assertEquals(20 until 1000, framesInside(0L..open, -20_000, 1000, 1000))
        assertEquals(0, framesInside(3_000_000L..open, 0, 1000, 1000).count())
        assertEquals(0, framesInside(0L..1_000_000L, 2_000_000, 1000, 1000).count())
    }

    @Test fun showsTimesOfTheOriginalRecording() {
        val pcm = java.io.File.createTempFile("test", ".pcm").apply { writeBytes(ByteArray(SAMPLE_RATE * 4)) }
        val engine = object : TimedEngine {
            override val maxSeconds = 20
            override fun transcribe(samples: ShortArray) = "سلام"
            override fun transcribeWords(samples: ShortArray) = listOf(Word("سلام", 0.5f, 1f))
        }
        val lines = ArrayList<String>()
        transcribe(pcm, engine, listOf(Turn(0f, 2f, 1)), 60f, {}, { it }) { text, _ ->
            if (text.isNotEmpty()) lines.add(text)
        }
        pcm.delete()
        assertEquals(listOf("۰۱:۰۰  شخص ۱: سلام"), lines)
    }
}
