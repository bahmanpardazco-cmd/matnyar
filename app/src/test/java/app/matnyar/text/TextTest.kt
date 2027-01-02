package app.matnyar.text

import app.matnyar.data.Word
import org.junit.Assert.assertEquals
import org.junit.Test

class TextTest {
    private fun words(text: String) = text.split(' ').mapIndexed { i, w -> Word(w, i.toFloat(), i + 0.9f) }
    private fun tidied(text: String) = tidy(words(text)).joinToString(" ") { it.text }

    @Test fun showsTimesInPersian() {
        assertEquals("۰۱:۰۵", clock(65.4f))
        assertEquals("۰۱:۰۰:۰۰", clock(3600f))
    }

    @Test fun latinNamesDoNotMixUpTheLine() {
        assertEquals("\u200fRecording 8\u200f، ۱۲ دی", "Recording 8".inText() + "، ۱۲ دی")
        assertEquals("جلسهٔ ۸", "جلسهٔ ۸".inText())
    }

    @Test fun joinsWordParts() {
        assertEquals("می\u200cشود", tidied("می شود"))
        assertEquals("کتاب\u200cها را نمی\u200cخواهم", tidied("کتاب ها را نمی خواهم"))
        assertEquals("کارها", tidied("کار ها")) // no half-space after a letter that never connects
        assertEquals("خانه\u200cای بزرگ\u200cتر", tidied("خانه ای بزرگ تر"))
        assertEquals("برنامه\u200cمون", tidied("برنامه مون"))
    }

    @Test fun leavesOtherWordsAlone() {
        for (text in listOf("این کتاب خوب است", "ای دوست", "ها چی گفتی", "من می")) assertEquals(text, tidied(text))
    }

    @Test fun joinedWordsKeepTheirTime() {
        assertEquals(listOf(Word("می\u200cشود", 0f, 1.9f)), tidy(words("می شود")))
        // A pause in between: two separate utterances.
        assertEquals(2, tidy(listOf(Word("کتاب", 0f, 1f), Word("ها", 5f, 6f))).size)
    }

    @Test fun writesPersianLetters() = assertEquals("علی کریمی", tidied("علي كريمي"))

    @Test fun searchIgnoresHalfSpacesAndLetterForms() {
        assertEquals("می شود".searchable(), "مي\u200cشود".searchable())
        assertEquals("apk", " APK ".searchable())
    }

    @Test fun correctsWholeWordsOnly() {
        assertEquals("کتاب، کطابخانه کتاب", applyCorrections("کطاب، کطابخانه کطاب", mapOf("کطاب" to "کتاب")))
        assertEquals("می\u200cرود", applyCorrections("می\u200cرود", mapOf("رود" to "رفت")))
        assertEquals(2, countWord("کطاب، کطابخانه کطاب", "کطاب"))
    }

    @Test fun correctionsDoNotFeedEachOther() {
        assertEquals("ب الف", applyCorrections("الف ب", mapOf("الف" to "ب", "ب" to "الف")))
    }

    @Test fun arabicLettersMatchPersianOnes() = assertEquals("خوب", applyCorrections("علي", mapOf("علی" to "خوب")))
}
