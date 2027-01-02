package app.matnyar.data

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {
    private val root = Files.createTempDirectory("meetings").toFile().apply { deleteOnExit() }
    private val line = Line(1, 1, listOf(Word("سلام", 0f, 1f)))

    private fun opened() = Library(root).apply { ready() }
    private fun titles(library: Library) = library.meetings.value!!.map { it.title }

    @Test fun keepsMeetingsNewestFirst() {
        val library = opened()
        library.add(Meeting("a", "قدیمی", 1, "x"))
        library.add(Meeting("b", "تازه", 2, "x"))
        library.update("a") { copy(title = "نام تازه") }
        library.update("missing") { copy(title = "هیچ") }
        library.ready()
        assertEquals(listOf("تازه", "نام تازه"), titles(library))
        assertEquals(listOf("تازه", "نام تازه"), titles(opened()))
        library.delete("b")
        library.ready()
        assertFalse(File(root, "b").exists())
        assertEquals(listOf("نام تازه"), titles(opened()))
    }

    @Test fun offersToGoOnAfterTheAppWasKilled() {
        val library = opened()
        library.add(Meeting("a", "", 1, "x", state = State.RUNNING))
        library.add(Meeting("b", "", 2, "x", state = State.RUNNING, lines = listOf(line))) // was writing minutes
        library.notes("a").add(listOf(Word("سلام", 0f, 1f)), 320_000)
        library.samples("a", 0f, 0f).writeText("x")
        library.samples("b", 0f, 0f).writeText("x")
        library.ready()
        val (b, a) = opened().meetings.value!!
        assertEquals(State.STOPPED, a.state)
        assertEquals(listOf("سلام"), a.lines.map { it.text })
        assertEquals(State.DONE, b.state)
        assertEquals(listOf(line), b.lines)
        assertTrue(a.problem.isNotEmpty())
        // The raw samples are large: they stay only where there is something to go on with.
        assertTrue(library.samples("a", 0f, 0f).exists())
        assertFalse(library.samples("b", 0f, 0f).exists())
    }

    @Test fun aDamagedFileDoesNotHideTheOthers() {
        opened().apply { add(Meeting("a", "سالم", 1, "x")) }.ready()
        File(root, "b").mkdirs()
        File(root, "b/meeting.json").writeText("{")
        File(root, "c").mkdirs() // left over from a failed import
        assertEquals(listOf("سالم"), titles(opened()))
        assertTrue(File(root, "b").exists())
        assertFalse(File(root, "c").exists())
    }

    @Test fun notesLeaveOutAPieceThatWasCutOff() {
        val notes = Notes(File(root, "words.txt"))
        assertEquals(emptyList<Word>() to 0L, notes.read())
        val words = listOf(Word("یک", 0.5f, 1f), Word("دو", 1f, 1.5f))
        notes.add(words, 320_000)
        notes.add(emptyList(), 640_000) // twenty seconds of silence
        File(root, "words.txt").appendText("\n960000\t41.0\t42.0\tسه")
        assertEquals(words to 640_000L, notes.read())
        val last = Word("سه", 41f, 42f)
        notes.add(listOf(last), 960_000)
        assertEquals(words + last to 960_000L, notes.read())
    }

    @Test fun forgetsOnlyTheWorkFiles() {
        val library = opened()
        library.add(Meeting("a", "", 1, "x"))
        library.ready()
        library.notes("a").add(emptyList(), 1)
        library.samples("a", 0f, 0f).writeText("x")
        library.forget("a")
        assertEquals(listOf("meeting.json"), File(root, "a").list()!!.toList())
    }

    @Test fun recognizesNewerVersions() {
        assertEquals(15, Updates.newer("v2.0.15", 14)?.number)
        assertNull(Updates.newer("v2.0.15", 15))
        assertNull(Updates.newer("nightly", 1))
    }
}
