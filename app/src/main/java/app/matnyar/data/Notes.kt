package app.matnyar.data

import java.io.File

/**
 * Words written down so far, saved piece by piece: stopped work can go on where it was,
 * even after the phone killed the app or ran out of battery.
 */
class Notes(private val file: File) {
    /** Adds the words of one more piece; the chosen part is now done until its second [heard]. */
    fun add(words: List<Word>, heard: Float) = file.appendText(
        words.joinToString("") { "${it.start}\t${it.end}\t${it.text}\n" } + "$heard\n",
    )

    /** All finished pieces and how far they reach; a piece that was cut off is left out. */
    fun read(): Pair<List<Word>, Float> {
        val words = ArrayList<Word>()
        val piece = ArrayList<Word>()
        var heard = 0f
        if (file.exists()) file.forEachLine { line ->
            val fields = line.split('\t', limit = 3)
            if (fields.size == 3) {
                piece.add(Word(fields[2], fields[0].toFloatOrNull() ?: return@forEachLine, fields[1].toFloatOrNull() ?: return@forEachLine))
            } else {
                heard = line.toFloatOrNull() ?: return@forEachLine
                words += piece
                piece.clear()
            }
        }
        return words to heard
    }

    fun delete() {
        file.delete()
    }
}
