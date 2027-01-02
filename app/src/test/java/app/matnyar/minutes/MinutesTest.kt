package app.matnyar.minutes

import app.matnyar.data.Line
import app.matnyar.data.Meeting
import app.matnyar.data.Mode
import app.matnyar.data.State
import app.matnyar.data.Word
import app.matnyar.data.meetingFrom
import app.matnyar.data.toJson
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val REPLY = """{"subject": "بودجه", "date": "", "time": "", "place": "", "chair": "رضا", "secretary": "", "present": "", "absent": "",
"summary": "خلاصه", "next": "", "agenda": [], "talks": [{"text": "قیمت‌ها", "line": 1}], "decisions": [{"text": "خرید", "line": 2}, {"text": " ", "line": 1}],
"tasks": [{"text": "تماس", "line": 99, "who": "سارا", "due": "شنبه"}], "open": []}"""

class MinutesTest {
    private fun lines(vararg texts: String) = texts.mapIndexed { i, text ->
        Line(i + 1, i % 2 + 1, text.split(' ').mapIndexed { k, w -> Word(w, i * 10f + k, i * 10f + k + 1) })
    }

    private fun meeting(lines: List<Line>, minutes: Minutes? = Minutes()) =
        Meeting("1", "جلسهٔ آزمایشی", 0, "file:/a", lines = lines, names = mapOf(2 to "سارا"), minutes = minutes)

    @Test fun splitsWithoutLosingWords() {
        val text = (1..5000).joinToString(" ") { if (it % 40 == 0) "کلمه$it\n" else "کلمه$it" }
        val parts = splitText(text, 1000)
        assertTrue(parts.all { it.length <= 1000 })
        val words = Regex("\\s+")
        assertEquals(text.trim().split(words), parts.flatMap { it.split(words) })
        assertEquals(listOf("ااا", "ااا", "ا"), splitText("ااااااا", 3))
    }

    @Test fun shortTextNeedsOneRequest() {
        val asked = ArrayList<Pair<String, JSONObject?>>()
        val minutes = writeMinutes(meeting(lines("سلام", "می خریم")), { _, text, schema -> asked.add(text to schema); REPLY }) {}
        assertEquals("[1] شخص ۱: سلام\n[2] سارا: می خریم", asked.single().first)
        assertNotNull(asked.single().second)
        assertEquals("بودجه", minutes[Field.SUBJECT])
        assertEquals(listOf(Item("خرید", 10f)), minutes[Section.DECISIONS])
        assertTrue(minutes.unchecked)
    }

    @Test fun longTextIsCondensedFirst() {
        val asked = ArrayList<String>()
        val long = lines(*Array(300) { "سلام دوستان ".repeat(8).trim() })
        writeMinutes(meeting(long), { _, text, schema -> asked.add(text); if (schema == null) "[7] نکته" else REPLY }) {}
        assertTrue(asked.size > 2)
        assertTrue(asked.dropLast(1).all { it.length <= 9_000 })
        assertEquals(List(asked.size - 1) { "[7] نکته" }.joinToString("\n"), asked.last())
    }

    @Test fun keepsWhatTheUserFilledIn() {
        val filled = Minutes(mapOf(Field.CHAIR to "علی", Field.SUBJECT to ""))
        val minutes = writeMinutes(meeting(lines("سلام"), filled), { _, _, _ -> REPLY }) {}
        assertEquals("علی", minutes[Field.CHAIR])
        assertEquals("بودجه", minutes[Field.SUBJECT])
    }

    @Test fun turnsLineNumbersIntoTimes() {
        val minutes = fromReply(REPLY, lines("الف", "ب"))
        assertEquals(0f, minutes[Section.TALKS].single().at)
        assertEquals(Item("تماس", -1f, "سارا", "شنبه"), minutes[Section.TASKS].single()) // there is no line 99
    }

    @Test fun savesEverything() {
        val full = Meeting(
            "1", "عنوان", 5, "content://a", 61.5f, 1.25f, 60f, Mode.GROQ, false, 3, State.STOPPED, "خطا",
            lines("سلام دوستان", "بله"), mapOf(1 to "رضا"), fromReply(REPLY, lines("الف", "ب")),
        )
        assertEquals(full, meetingFrom(JSONObject(full.toJson().toString())))
        val fresh = Meeting("2", "", 0, "")
        assertEquals(fresh, meetingFrom(JSONObject(fresh.toJson().toString())))
        assertNull(meetingFrom(JSONObject(fresh.toJson().toString())).minutes)
    }

    @Test fun suggestsDecisionsAndTasks() {
        val found = suggestions(lines("خب قرار شد فردا بخریم", "هیچ", "لطفا تا سه‌شنبه گزارش را بفرست"))
        assertEquals(listOf(Section.DECISIONS, Section.TASKS), found.map { it.first })
        assertEquals(listOf(0f, 20f), found.map { it.second.at })
    }

    @Test fun wordFilesAreValid() {
        val minutes = fromReply(REPLY, lines("الف", "ب")).with(Field.SUMMARY, "قیمت < ۵ & «خوب»\u0001\nسطر دوم").with(Field.PRESENT, "رضا، سارا")
        val out = ByteArrayOutputStream()
        writeWord(documentOf(meeting(lines("الف"), minutes), Content.MINUTES), out)
        val parts = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val bytes = zip.readBytes()
                DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(bytes)) // throws on broken XML
                parts[entry.name] = String(bytes)
            }
        }
        val body = parts.getValue("word/document.xml")
        for (text in listOf("بودجه", "قیمت &lt; ۵ &amp; «خوب»", "سطر دوم", "امضای حاضران", "تماس", "شنبه")) assertTrue(text, body.contains(text))
        assertFalse(body.contains("موارد باز")) // empty parts are left out
        assertTrue(parts.keys.containsAll(listOf("[Content_Types].xml", "_rels/.rels", "word/styles.xml", "word/footer.xml")))
    }

    @Test fun plainTextLeavesOutEmptyEntries() {
        val text = fromReply(REPLY, lines("الف", "ب")).with(Section.OPEN, listOf(Item(" "))).plainText()
        assertTrue(text.contains("۱. تماس، مسئول: سارا، مهلت: شنبه"))
        assertFalse(text.contains("مکان") || text.contains("موارد باز"))
    }

    @Test fun emptyEntriesAreNotPrinted() {
        val minutes = Minutes().with(Section.DECISIONS, listOf(Item(""), Item("خرید"))).with(Section.TASKS, listOf(Item(" ")))
        val blocks = documentOf(meeting(lines("الف"), minutes), Content.MINUTES)
        assertEquals(listOf(Block.Heading("تصمیم‌ها"), Block.Entry("۱.", "خرید")), blocks.filter { it is Block.Heading || it is Block.Entry })
    }

}
