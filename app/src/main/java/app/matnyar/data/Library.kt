package app.matnyar.data

import android.net.Uri
import app.matnyar.text.toLines
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors

/**
 * All meetings, kept in the app's private folder: one folder per meeting with its text and, when
 * the recording was made here or sent from another app, the audio itself.
 * Every change goes through one thread, so nothing is lost when a screen and the worker both write.
 */
class Library(private val root: File) {
    private val disk = Executors.newSingleThreadExecutor()
    private val all = MutableStateFlow<List<Meeting>?>(null)

    /** Newest first; null until they have been read. */
    val meetings: StateFlow<List<Meeting>?> = all

    init {
        disk.execute { all.value = read() }
    }

    fun newId(): String = UUID.randomUUID().toString()
    fun folder(id: String) = File(root, id).apply { mkdirs() }
    fun notes(id: String) = Notes(File(folder(id), "words.txt"))

    /** Raw samples of the chosen part, kept so that stopped work can go on without reading the file again. */
    fun samples(id: String, from: Float, to: Float) = File(folder(id), "$from-$to$SAMPLES")

    /** Throws away everything that was kept for going on with stopped work. */
    fun forget(id: String) {
        notes(id).delete()
        folder(id).listFiles()?.filter { SAMPLES in it.name }?.forEach { it.delete() }
    }

    fun add(meeting: Meeting) = disk.execute {
        write(meeting)
        all.value = (listOf(meeting) + all.value.orEmpty()).sortedByDescending { it.created }
    }

    fun update(id: String, change: Meeting.() -> Meeting) = disk.execute {
        val old = all.value.orEmpty().find { it.id == id } ?: return@execute
        val new = old.change()
        if (new == old) return@execute
        write(new)
        all.value = all.value.orEmpty().map { if (it.id == id) new else it }
    }

    fun delete(id: String) = disk.execute {
        all.value = all.value.orEmpty().filter { it.id != id }
        File(root, id).deleteRecursively()
    }

    /** Waits until the archive has been read and every change so far is made: not for the main thread. */
    fun ready() {
        disk.submit {}.get()
    }

    /** The meeting with every change made so far. Waits for the disk: not for the main thread. */
    fun get(id: String): Meeting? = disk.submit<Meeting?> { all.value.orEmpty().find { it.id == id } }.get()

    private fun write(meeting: Meeting) {
        val target = File(folder(meeting.id), DATA)
        val fresh = File(target.path + ".new")
        fresh.writeText(meeting.toJson().toString())
        fresh.renameTo(target) // all or nothing, even when the phone switches off right now
    }

    private fun read(): List<Meeting> = root.listFiles().orEmpty().mapNotNull { dir ->
        try {
            val data = File(dir, DATA)
            val recording = File(dir, RECORDING)
            when {
                data.exists() -> meetingFrom(JSONObject(data.readText())).let {
                    if (it.busy) interrupted(it, "سیستم گوشی کار را نیمه‌تمام بست.").also(::write) else it
                }
                // A recording that was cut off before it could be registered.
                recording.length() > 0 -> Meeting(
                    id = dir.name,
                    title = "ضبط نیمه‌تمام",
                    created = recording.lastModified(),
                    audio = Uri.fromFile(recording).toString(),
                ).also(::write)
                else -> null.also { dir.deleteRecursively() }
            }
        } catch (e: Exception) {
            null // one damaged file must not hide the other meetings
        }
    }.sortedByDescending { it.created }

    /** The meeting after its work ended early, with what is already written down. */
    fun interrupted(meeting: Meeting, problem: String): Meeting {
        val words = notes(meeting.id).read().first
        val unfinished = words.isNotEmpty() || meeting.lines.isEmpty()
        if (!unfinished) forget(meeting.id)
        return meeting.copy(
            state = if (unfinished) State.STOPPED else State.DONE,
            lines = if (unfinished) toLines(words, emptyList()) else meeting.lines,
            problem = problem,
        )
    }

    companion object {
        const val RECORDING = "recording.aac"
        private const val SAMPLES = ".pcm"
        private const val DATA = "meeting.json"
    }
}
