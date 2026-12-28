package app.matnyar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        val turns = listOf(Turn(0f, 2f, 1), Turn(3f, 6f, 2))
        val words = listOf(Word("سلام", 0.5f, 1f), Word("علیک", 2.7f, 2.9f), Word("سلام", 3f, 3.5f))
        assertEquals(listOf("سلام", "علیک سلام"), assignWords(words, turns))
    }

    @Test fun formatsTimeAndSpeaker() {
        assertEquals("۰۱:۰۵  شخص ۲: خوبی؟", formatTurn(Turn(65.4f, 70f, 2), "خوبی؟"))
        assertEquals("۰۱:۰۰:۰۰  شخص ۱: بله", formatTurn(Turn(3600f, 3601f, 1), "بله"))
    }

    @Test fun renamesSpeakersButNotSpokenText() {
        val text = formatTurn(Turn(0f, 2f, 1), "شخص ۲: کیست؟") + "\n" + formatTurn(Turn(3f, 4f, 2), "منم")
        assertEquals(listOf("شخص ۱", "شخص ۲"), speakerNames(text))
        val named = renameSpeakers(text, mapOf("شخص ۲" to "رضا"))
        assertEquals("۰۰:۰۰  شخص ۱: شخص ۲: کیست؟\n۰۰:۰۳  رضا: منم", named)
        assertEquals(listOf("شخص ۱", "رضا"), speakerNames(named))
    }

    @Test fun correctsWholeWordsOnly() {
        assertEquals("کتاب، کطابخانه کتاب", applyCorrections("کطاب، کطابخانه کطاب", mapOf("کطاب" to "کتاب")))
        assertEquals("می\u200cرود", applyCorrections("می\u200cرود", mapOf("رود" to "رفت")))
    }

    @Test fun correctionsDoNotFeedEachOther() {
        assertEquals("ب الف", applyCorrections("الف ب", mapOf("الف" to "ب", "ب" to "الف")))
    }

    @Test fun arabicLettersMatchPersianOnes() {
        assertEquals("خوب", applyCorrections("علي", mapOf("علی" to "خوب")))
    }

    @Test fun findsWordAtCursor() {
        assertEquals(5..8, wordAt("سلام خوبی؟", 7))
        assertEquals(5..8, wordAt("سلام خوبی؟", 9))
        assertNull(wordAt("", 0))
        assertNull(wordAt("a  b", 2))
    }
}
