package app.matnyar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MinutesTest {
    @Test fun splitsWithoutLosingWords() {
        val text = (1..5000).joinToString(" ") { if (it % 40 == 0) "کلمه$it\n" else "کلمه$it" }
        val parts = splitText(text, 1000)
        assertTrue(parts.all { it.length <= 1000 })
        val words = Regex("\\s+")
        assertEquals(text.trim().split(words), parts.flatMap { it.split(words) })
    }

    @Test fun splitsTextWithoutSpaces() {
        assertEquals(listOf("ااا", "ااا", "ا"), splitText("ااااااا", 3))
    }

    @Test fun shortTextNeedsOneRequest() {
        val sent = ArrayList<String>()
        assertEquals("نتیجه", writeMinutes("سلام", { _, text -> sent.add(text); "نتیجه" }, {}))
        assertEquals(listOf("سلام"), sent)
    }

    @Test fun longTextIsCondensedFirst() {
        val sent = ArrayList<String>()
        writeMinutes("سلام دوستان ".repeat(2000), { _, text -> sent.add(text); "نکته${sent.size}" }, {})
        assertEquals("نکته1\nنکته2\nنکته3", sent.last())
    }
}
