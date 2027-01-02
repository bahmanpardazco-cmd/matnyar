package app.matnyar.text

import app.matnyar.data.Line
import app.matnyar.data.Meeting
import app.matnyar.data.Turn
import app.matnyar.data.Word

private const val MAX_PAUSE = 2f // seconds; a longer silence starts a new line
private const val LONG_LINE = 40f // after this long a line ends at the next short pause
private const val SHORT_PAUSE = 0.4f
private const val LONGEST_LINE = 90f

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

/** The speaker of each word: whose turn it was spoken in, or nearest to. 0 when there are no turns. */
fun speakersOf(words: List<Word>, turns: List<Turn>): List<Int> {
    if (turns.isEmpty()) return List(words.size) { 0 }
    var started = 0 // turns that began before the word; both lists are in order of time
    return words.map { word ->
        val middle = (word.start + word.end) / 2
        while (started < turns.size && turns[started].start <= middle) started++
        while (started > 0 && turns[started - 1].start > middle) started--
        // Turns overlap only a few deep, so a small neighbourhood is enough.
        turns.subList(maxOf(0, started - 8), minOf(turns.size, started + 1)).minWith(
            compareBy<Turn>(
                { maxOf(it.start - middle, middle - it.end, 0f) },
                { it.end - it.start }, // overlapping turns: the shorter one
            ),
        ).speaker
    }
}

/** Puts words into lines: a new one for every change of speaker, long pause or overlong paragraph. */
fun toLines(words: List<Word>, turns: List<Turn>): List<Line> {
    val speakers = speakersOf(words, turns)
    val lines = ArrayList<Line>()
    var from = 0
    for (i in 1..words.size) {
        if (i < words.size && speakers[i] == speakers[from]) {
            val pause = words[i].start - words[i - 1].end
            val length = words[i].end - words[from].start
            if (pause < MAX_PAUSE && length < LONGEST_LINE && (length < LONG_LINE || pause < SHORT_PAUSE)) continue
        }
        lines.add(Line(lines.size + 1, speakers[from], words.subList(from, i).toList()))
        from = i
    }
    return lines
}

/**
 * Gives edited text the times of the words it came from, so that playing a line and telling
 * speakers apart still work. Words that did not change keep their exact time; changed ones share
 * the time of the words they replace.
 */
fun retime(old: List<Word>, text: String): List<Word> {
    val new = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (old.isEmpty()) return emptyList()
    val out = ArrayList<Word>(new.size)
    for ((was, now) in changes(old.map { it.text }, new)) {
        if (now.isEmpty()) continue
        if (was.size == now.size) { // also every unchanged stretch
            for (k in 0 until now.size) out.add(old[was.first + k].copy(text = new[now.first + k]))
            continue
        }
        val from = if (was.isEmpty()) out.lastOrNull()?.end ?: old.first().start else old[was.first].start
        val to = if (was.isEmpty()) from else old[was.last].end
        val letters = now.sumOf { new[it].length }.toFloat()
        var at = from
        for (j in now) {
            val end = at + (to - from) * new[j].length / letters
            out.add(Word(new[j], at, end))
            at = end
        }
    }
    return out
}

private val IntRange.size get() = maxOf(0, last - first + 1)

/** Splits two word lists into stretches that are the same in both and stretches that differ, in order. */
fun changes(old: List<String>, new: List<String>): List<Pair<IntRange, IntRange>> {
    val same = Array(old.size + 1) { IntArray(new.size + 1) } // longest common part from here on
    for (i in old.indices.reversed()) for (j in new.indices.reversed()) {
        same[i][j] = if (old[i] == new[j]) same[i + 1][j + 1] + 1 else maxOf(same[i + 1][j], same[i][j + 1])
    }
    val out = ArrayList<Pair<IntRange, IntRange>>()
    var i = 0
    var j = 0
    while (i < old.size || j < new.size) {
        val fromI = i
        val fromJ = j
        if (i < old.size && j < new.size && old[i] == new[j]) {
            while (i < old.size && j < new.size && old[i] == new[j]) { i++; j++ }
        } else {
            while (i < old.size && j < new.size && old[i] != new[j]) if (same[i + 1][j] >= same[i][j + 1]) i++ else j++
            if (i == old.size || j == new.size) { i = old.size; j = new.size }
        }
        out.add(fromI until i to (fromJ until j))
    }
    return out
}

/** The words the user replaced in a line, as wrong → right, leaving out longer rewrites. */
fun replacements(before: String, after: String): List<Pair<String, String>> {
    val old = before.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val new = after.split(Regex("\\s+")).filter { it.isNotEmpty() }
    return changes(old, new)
        .map { (was, now) -> was.joinToString(" ") { old[it] } to now.joinToString(" ") { new[it] } }
        .filter { (wrong, right) -> wrong != right && wrong.isNotEmpty() && right.isNotEmpty() && wrong.count { it == ' ' } < 4 }
        .distinct()
}

/** Changes the text of a line; null when nothing is left of it. */
fun Line.edited(text: String): Line? = retime(words, text).takeIf { it.isNotEmpty() }?.let { copy(words = it) }

/** The whole transcript as plain text, one line per paragraph. */
fun Meeting.plainText(): String = lines.joinToString("\n") { line ->
    clock(line.start) + "  " + (if (line.speaker > 0) nameOf(line.speaker).inText() + ": " else "") + line.text
}
