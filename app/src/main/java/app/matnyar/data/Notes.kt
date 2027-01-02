package app.matnyar.data

import java.io.File

private const val END = "\u0003" // closes a finished piece; no word contains this character

/**
 * Words written down so far, saved piece by piece: stopped work can go on where it was,
 * even after the phone killed the app or ran out of battery.
 */
class Notes(private val file: File) {
    /** Adds the words of one more piece; the chosen part is now done up to the sample [heard]. */
    fun add(words: List<Word>, heard: Long) = file.appendText(
        // One line per piece, begun on a fresh line: one that was cut off earlier cannot spoil it.
        "\n$heard\t" + words.joinToString("") { "${it.start}\t${it.end}\t${it.text}\t" } + END,
    )

    /** All finished pieces and how far they reach; a piece that was cut off is left out. */
    fun read(): Pair<List<Word>, Long> {
        val words = ArrayList<Word>()
        var heard = 0L
        if (file.exists()) file.forEachLine { line ->
            val fields = line.split('\t')
            if (fields.last() != END) return@forEachLine
            heard = fields[0].toLong()
            for (i in 1 until fields.size - 1 step 3) words.add(Word(fields[i + 2], fields[i].toFloat(), fields[i + 1].toFloat()))
        }
        return words to heard
    }

    fun delete() {
        file.delete()
    }
}
