package app.matnyar.speech

import app.matnyar.data.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnginesTest {
    @Test fun joinsWordPieces() {
        val words = joinTokens(listOf("▁کتاب", "خانه", "▁باز", "▁"), listOf(1f, 2f, 3f, 4f))
        assertEquals(listOf("کتابخانه", "باز"), words.map { it.text })
        assertEquals(listOf(1f, 3f), words.map { it.start })
        assertTrue(words[0].end in 2f..3f)
        assertEquals(listOf("کتاب", "باز"), joinTokens(listOf(" کتاب", " باز"), listOf(1f, 2f)).map { it.text })
    }

    @Test fun spreadsWordsWithoutTimes() {
        assertEquals(listOf(Word("سلام", 0f, 4f), Word("خوبی", 4f, 8f)), spread(" سلام  خوبی ", 8f))
        assertTrue(spread("", 8f).isEmpty())
    }
}
