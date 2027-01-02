package app.matnyar.text

import android.content.Context

private const val WORD_CHARS = "\\p{L}\\p{M}\\p{N}\\u200c"

/** Arabic and Persian forms of the same letter count as equal. */
private fun normalize(s: String) = s.replace('ي', 'ی').replace('ك', 'ک')

/** Finds any of [words] as whole words. */
private fun finder(words: Collection<String>) = Regex(
    "(?<![$WORD_CHARS])(?:" + words.sortedByDescending { it.length }.joinToString("|") { word ->
        word.map { c ->
            when (c) {
                'ی' -> "[یي]"
                'ک' -> "[کك]"
                else -> Regex.escape(c.toString())
            }
        }.joinToString("")
    } + ")(?![$WORD_CHARS])",
)

/** Replaces whole words only, all in one pass so that one correction never feeds another. */
fun applyCorrections(text: String, corrections: Map<String, String>): String {
    val byWord = corrections.filterKeys { it.isNotBlank() }.mapKeys { normalize(it.key) }
    if (byWord.isEmpty()) return text
    return finder(byWord.keys).replace(text) { byWord.getValue(normalize(it.value)) }
}

/** How often [word] stands in [text] as a whole word. */
fun countWord(text: String, word: String): Int =
    if (word.isBlank()) 0 else finder(listOf(normalize(word))).findAll(text).count()

/** Corrections the user chose to keep for later recordings; stored on the phone only. */
class CorrectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("corrections", Context.MODE_PRIVATE)

    fun all(): Map<String, String> = prefs.all.mapValues { it.value.toString() }.toSortedMap()
    fun save(wrong: String, right: String) = prefs.edit().putString(wrong, right).apply()
    fun remove(wrong: String) = prefs.edit().remove(wrong).apply()
}
