package app.matnyar.data

import app.matnyar.minutes.Minutes
import app.matnyar.minutes.minutesFrom
import app.matnyar.minutes.toJson
import app.matnyar.text.fa
import app.matnyar.text.searchable
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** One spoken word; times are seconds in the original recording. */
data class Word(val text: String, val start: Float, val end: Float)

/** One person speaking without a long break. */
data class Turn(val start: Float, val end: Float, val speaker: Int)

/** A paragraph of the transcript, never empty. Speaker 0 means speakers were not told apart. */
data class Line(val id: Int, val speaker: Int, val words: List<Word>) {
    val start get() = words.first().start
    val end get() = words.last().end
    val text by lazy { words.joinToString(" ") { it.text } }

    /** The text as it is compared in a search. */
    val plain by lazy { text.searchable() }
}

enum class Mode { OFFLINE, GROQ, GOOGLE }

enum class State { DRAFT, QUEUED, RUNNING, STOPPED, DONE }

data class Meeting(
    val id: String,
    val title: String,
    /** When the meeting took place as far as we know, in milliseconds. */
    val created: Long,
    /** The address of the recording: another app's content or a file of ours. */
    val audio: String,
    /** Length of the recording in seconds, 0 when unknown. */
    val seconds: Float = 0f,
    /** The part to transcribe, in seconds; [to] 0 means until the end. */
    val from: Float = 0f,
    val to: Float = 0f,
    val mode: Mode = Mode.OFFLINE,
    val split: Boolean = true,
    /** How many people speak, 0 to find out. */
    val people: Int = 0,
    val state: State = State.DRAFT,
    /** Why the last work on this meeting stopped, for the user; empty when it went well. */
    val problem: String = "",
    val lines: List<Line> = emptyList(),
    val names: Map<Int, String> = emptyMap(),
    val minutes: Minutes? = null,
) {
    val busy get() = state == State.QUEUED || state == State.RUNNING
    val speakers by lazy { lines.map { it.speaker }.filter { it > 0 }.distinct().sorted() }
    fun nameOf(speaker: Int) = names[speaker] ?: "شخص $speaker".fa()
}

inline fun <reified T : Enum<T>> named(name: String?, other: T): T = enumValues<T>().find { it.name == name } ?: other

fun Meeting.toJson(): JSONObject = JSONObject()
    .put("id", id).put("title", title).put("created", created).put("audio", audio)
    .put("seconds", seconds.toDouble()).put("from", from.toDouble()).put("to", to.toDouble())
    .put("mode", mode.name).put("split", split).put("people", people)
    .put("state", state.name).put("problem", problem)
    .put("lines", JSONArray().also { all ->
        for (line in lines) all.put(JSONObject().put("id", line.id).put("speaker", line.speaker).put("words", packed(line.words)))
    })
    .put("names", JSONObject().also { all -> names.forEach { (speaker, name) -> all.put(speaker.toString(), name) } })
    .put("minutes", minutes?.toJson())

fun meetingFrom(json: JSONObject): Meeting {
    val lines = json.optJSONArray("lines") ?: JSONArray()
    val names = json.optJSONObject("names") ?: JSONObject()
    return Meeting(
        id = json.getString("id"),
        title = json.optString("title"),
        created = json.optLong("created"),
        audio = json.optString("audio"),
        seconds = json.optDouble("seconds", 0.0).toFloat(),
        from = json.optDouble("from", 0.0).toFloat(),
        to = json.optDouble("to", 0.0).toFloat(),
        mode = named(json.optString("mode"), Mode.OFFLINE),
        split = json.optBoolean("split", true),
        people = json.optInt("people"),
        state = named(json.optString("state"), State.DRAFT),
        problem = json.optString("problem"),
        lines = List(lines.length()) {
            val line = lines.getJSONObject(it)
            Line(line.getInt("id"), line.getInt("speaker"), unpacked(line.getJSONArray("words")))
        }.filter { it.words.isNotEmpty() },
        names = names.keys().asSequence().associate { it.toInt() to names.getString(it) },
        minutes = json.optJSONObject("minutes")?.let(::minutesFrom),
    )
}

// A long meeting has tens of thousands of words: text, start, end, text, start, end … in hundredths of a second.
private fun packed(words: List<Word>) = JSONArray().also { all ->
    for (w in words) all.put(w.text).put((w.start * 100).roundToInt()).put((w.end * 100).roundToInt())
}

private fun unpacked(all: JSONArray) = List(all.length() / 3) {
    Word(all.getString(it * 3), all.getInt(it * 3 + 1) / 100f, all.getInt(it * 3 + 2) / 100f)
}
