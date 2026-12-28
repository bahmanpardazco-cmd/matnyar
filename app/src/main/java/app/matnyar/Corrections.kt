package app.matnyar

import android.content.Context

private const val WORD_CHARS = "\\p{L}\\p{M}\\p{N}\\u200c"

/** Arabic and Persian forms of the same letter count as equal. */
private fun normalize(s: String) = s.replace('ي', 'ی').replace('ك', 'ک')

/** Replaces whole words only, all in one pass so that one correction never feeds another. */
fun applyCorrections(text: String, corrections: Map<String, String>): String {
    val byWord = corrections.filterKeys { it.isNotBlank() }.mapKeys { normalize(it.key) }
    if (byWord.isEmpty()) return text
    val any = byWord.keys.sortedByDescending { it.length }.joinToString("|") { word ->
        word.map { c ->
            when (c) {
                'ی' -> "[یي]"
                'ک' -> "[کك]"
                else -> Regex.escape(c.toString())
            }
        }.joinToString("")
    }
    return Regex("(?<![$WORD_CHARS])(?:$any)(?![$WORD_CHARS])")
        .replace(text) { byWord.getValue(normalize(it.value)) }
}

/** The word touching [position], or null when there is none. */
fun wordAt(text: CharSequence, position: Int): IntRange? {
    fun isWord(c: Char) = c.isLetterOrDigit() || c == '\u200c' || c.category == CharCategory.NON_SPACING_MARK
    var start = position.coerceIn(0, text.length)
    var end = start
    while (start > 0 && isWord(text[start - 1])) start--
    while (end < text.length && isWord(text[end])) end++
    return if (start == end) null else start until end
}

/** Corrections the user chose to keep for later recordings; stored on the phone only. */
class CorrectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("corrections", Context.MODE_PRIVATE)

    fun all(): Map<String, String> = prefs.all.mapValues { it.value.toString() }.toSortedMap()
    fun save(wrong: String, right: String) = prefs.edit().putString(wrong, right).apply()
    fun remove(wrong: String) = prefs.edit().remove(wrong).apply()
}
