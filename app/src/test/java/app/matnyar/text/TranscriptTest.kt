package app.matnyar.text

import app.matnyar.data.Line
import app.matnyar.data.Meeting
import app.matnyar.data.Turn
import app.matnyar.data.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptTest {
    @Test fun mergesPausesAndNumbersSpeakersByAppearance() {
        val turns = mergeTurns(listOf(Turn(5f, 7f, 0), Turn(0f, 2f, 3), Turn(2.5f, 4f, 3), Turn(8f, 9f, 3)))
        assertEquals(listOf(Turn(0f, 4f, 1), Turn(5f, 7f, 2), Turn(8f, 9f, 1)), turns)
    }

    @Test fun skipsShortInterjectionInsideATurn() {
        assertEquals(listOf(Turn(0f, 10f, 1)), mergeTurns(listOf(Turn(0f, 10f, 0), Turn(4f, 4.5f, 1))))
    }

    @Test fun givesWordsToTheRightSpeaker() {
        val turns = listOf(Turn(0f, 2f, 1), Turn(3f, 6f, 2), Turn(4f, 5f, 1))
        val words = listOf(Word("سلام", 0.5f, 1f), Word("علیک", 2.7f, 2.9f), Word("بله", 4.4f, 4.6f), Word("خب", 5.5f, 5.8f))
        assertEquals(listOf(1, 2, 1, 2), speakersOf(words, turns))
        assertEquals(listOf(0, 0, 0, 0), speakersOf(words, emptyList()))
    }

    @Test fun startsALineForEverySpeakerAndLongPause() {
        val words = listOf(Word("سلام", 0f, 1f), Word("دوستان", 1f, 2f), Word("سلام", 3f, 4f), Word("خب", 8f, 9f))
        val lines = toLines(words, listOf(Turn(0f, 2f, 1), Turn(3f, 9f, 2)))
        assertEquals(listOf("سلام دوستان", "سلام", "خب"), lines.map { it.text })
        assertEquals(listOf(1, 2, 2), lines.map { it.speaker })
        assertEquals(listOf(0f, 3f, 8f), lines.map { it.start })
        assertTrue(toLines(emptyList(), emptyList()).isEmpty())
    }

    @Test fun breaksOverlongLines() {
        val lines = toLines(List(600) { Word("کلمه", it * 0.5f, it * 0.5f + 0.5f) }, emptyList())
        assertTrue(lines.all { it.end - it.start <= 91 })
        assertEquals(600, lines.sumOf { it.words.size })
    }

    @Test fun editedWordsKeepTheirTime() {
        val old = listOf(Word("کطاب", 0f, 1f), Word("خوب", 1f, 2f), Word("خونه", 2f, 4f))
        assertEquals(old.map { it.start }, retime(old, "کتاب خوب خانه").map { it.start })
        assertEquals(listOf("کتاب", "خوب", "خونه"), retime(old, "کتاب خوب خونه").map { it.text })
        // One word becomes two: they share its time.
        assertEquals(listOf(Word("خا", 2f, 3f), Word("نه", 3f, 4f)), retime(old, "کطاب خوب خا نه").takeLast(2))
        assertEquals(listOf(Word("خوب", 1f, 2f)), retime(old, "خوب"))
        val longer = retime(old, "کطاب خیلی خوب خونه بود")
        assertEquals(listOf("کطاب", "خیلی", "خوب", "خونه", "بود"), longer.map { it.text })
        assertEquals(longer.map { it.start }.sorted(), longer.map { it.start })
    }

    @Test fun findsWhatTheUserReplaced() {
        assertEquals(listOf("خونه" to "خانه"), replacements("علی رفت خونه", "علی رفت خانه"))
        assertEquals(listOf("صرف نظر" to "صرفنظر"), replacements("ما صرف نظر کردیم", "ما صرفنظر کردیم"))
        assertTrue(replacements("الف ب پ ت ث ج", "یک دو سه چهار").isEmpty()) // rewritten, not corrected
        assertTrue(replacements("سلام", "سلام دوستان").isEmpty())
    }

    @Test fun anEmptiedLineDisappears() {
        val line = Line(1, 1, listOf(Word("خب", 0f, 1f)))
        assertNull(line.edited("  "))
        assertEquals("خوب", line.edited("خوب")?.text)
    }

    @Test fun writesPlainText() {
        val lines = listOf(Line(1, 1, listOf(Word("سلام", 65f, 66f))), Line(2, 2, listOf(Word("علیک", 67f, 68f))))
        val meeting = Meeting("1", "جلسه", 0, "", lines = lines, names = mapOf(2 to "رضا"))
        assertEquals("۰۱:۰۵  شخص ۱: سلام\n۰۱:۰۷  رضا: علیک", meeting.plainText())
    }
}
