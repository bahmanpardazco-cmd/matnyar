package app.matnyar

import java.io.File

/** One person speaking without a long break; times are in seconds. */
data class Turn(val start: Float, val end: Float, val speaker: Int)

data class Word(val text: String, val start: Float, val end: Float)

private const val MAX_PAUSE = 2f
private const val PADDING = 0.1f

/** Joins neighbouring segments of one speaker and numbers speakers 1, 2, … by first appearance. */
fun mergeTurns(segments: List<Turn>): List<Turn> {
    val numbers = HashMap<Int, Int>()
    val turns = ArrayList<Turn>()
    for (s in segments.sortedBy { it.start }) {
        val last = turns.lastOrNull()
        // A very short interjection inside someone's turn is already part of that turn's audio.
        if (last != null && s.end <= last.end && s.end - s.start < 1f) continue
        val speaker = numbers.getOrPut(s.speaker) { numbers.size + 1 }
        if (last != null && last.speaker == speaker && s.start - last.end <= MAX_PAUSE) {
            turns[turns.lastIndex] = last.copy(end = maxOf(last.end, s.end))
        } else {
            turns.add(Turn(s.start, s.end, speaker))
        }
    }
    return turns
}

/** Gives each word to the turn it was spoken in, or the nearest one. Returns one text per turn. */
fun assignWords(words: List<Word>, turns: List<Turn>): List<String> {
    if (turns.isEmpty()) return emptyList()
    val texts = List(turns.size) { ArrayList<String>() }
    for (w in words) {
        val middle = (w.start + w.end) / 2
        val i = turns.indices.minWith(
            compareBy<Int>(
                { maxOf(turns[it].start - middle, middle - turns[it].end, 0f) },
                { turns[it].end - turns[it].start }, // overlapping turns: the shorter one
            ),
        )
        texts[i].add(w.text.trim())
    }
    return texts.map { it.joinToString(" ").trim() }
}

fun formatTurn(turn: Turn, text: String): String =
    clock(turn.start.toInt()) + persianDigits("  شخص ${turn.speaker}: ") + text

/** Seconds as ۰۱:۰۵ or ۰۱:۰۰:۰۰. */
fun clock(s: Int): String = persianDigits(
    (if (s >= 3600) listOf(s / 3600, s / 60 % 60, s % 60) else listOf(s / 60, s % 60))
        .joinToString(":") { it.toString().padStart(2, '0') },
)

/** The speaker name in a line made by [formatTurn]. */
private val SPEAKER = Regex("(?m)^([۰-۹:]+  )([^:\\n]+)(?=: )")

fun speakerNames(text: String): List<String> =
    SPEAKER.findAll(text).map { it.groupValues[2] }.distinct().toList()

/** Renames speakers at the start of lines only; what people said stays as it is. */
fun renameSpeakers(text: String, names: Map<String, String>): String =
    SPEAKER.replace(text) { it.groupValues[1] + (names[it.groupValues[2]] ?: it.groupValues[2]) }

private fun persianDigits(s: String) = s.map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")

/**
 * Runs [engine] over the audio and hands out finished text with progress (0..100).
 * With [turns] every text is one line of the conversation, otherwise a piece of running text.
 * [offset] is where the audio starts in the original recording, in seconds; shown times include it.
 */
fun transcribe(
    pcm: File,
    engine: Engine,
    turns: List<Turn>?,
    offset: Float,
    checkCancelled: () -> Unit,
    correct: (String) -> String,
    emit: (text: String, percent: Int) -> Unit,
) {
    fun line(turn: Turn, text: String) = formatTurn(turn.copy(start = turn.start + offset), correct(text))
    if (turns == null) {
        forEachChunk(pcm, engine.maxSeconds) { samples, _, percent ->
            checkCancelled()
            emit(correct(engine.transcribe(samples).trim()), percent)
        }
    } else if (engine is TimedEngine) {
        val words = ArrayList<Word>()
        forEachChunk(pcm, engine.maxSeconds) { samples, start, percent ->
            checkCancelled()
            val chunkStart = start.toFloat() / SAMPLE_RATE
            engine.transcribeWords(samples).mapTo(words) { Word(it.text, it.start + chunkStart, it.end + chunkStart) }
            emit("", percent)
        }
        assignWords(words, turns).forEachIndexed { i, text ->
            if (text.isNotEmpty()) emit(line(turns[i], text), 100)
        }
    } else {
        for (turn in turns) {
            val parts = ArrayList<String>()
            var progress = 0
            val from = (maxOf(0f, turn.start - PADDING) * SAMPLE_RATE).toLong()
            val to = ((turn.end + PADDING) * SAMPLE_RATE).toLong()
            forEachChunk(pcm, engine.maxSeconds, from, to) { samples, _, percent ->
                checkCancelled()
                parts.add(engine.transcribe(samples).trim())
                progress = percent
            }
            val text = parts.joinToString(" ").trim()
            emit(if (text.isEmpty()) "" else line(turn, text), progress)
        }
    }
}
