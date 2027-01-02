package app.matnyar.text

import app.matnyar.data.Word

/** Shows digits the Persian way. */
fun String.fa(): String = map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")
fun Int.fa(): String = toString().fa()

/** Seconds as ۰۱:۰۵ or ۰۱:۰۰:۰۰. */
fun clock(seconds: Float): String {
    val s = seconds.toInt()
    return (if (s >= 3600) listOf(s / 3600, s / 60 % 60, s % 60) else listOf(s / 60, s % 60))
        .joinToString(":") { it.toString().padStart(2, '0') }.fa()
}

/** Arabic and Persian forms of the same letter count as equal, and so do joined and separate word parts. */
fun String.searchable(): String =
    replace('ي', 'ی').replace('ك', 'ک').replace('\u200c', ' ').replace(Regex("\\s+"), " ").trim().lowercase()

/**
 * A name inside a Persian text. Latin letters pull the punctuation and digits around them to their side;
 * marks that cannot be seen keep everything in its place.
 */
fun String.inText(): String = if (any { it.isLetter() && it < '\u0590' }) "\u200f$this\u200f" else this

private const val HALF_SPACE = '\u200c'
private const val MARKS = "،؛.؟!:"
private const val NOT_JOINING = "اآأدذرزژو" // letters that never connect to the next one

private val BEFORE_VERBS = setOf("می", "نمی", "برمی", "برنمی", "درمی", "درنمی", "بازمی", "وامی", "فرومی")
private val ENDINGS = setOf(
    "ها", "های", "هایی", "هایم", "هایت", "هایش", "هایمان", "هایتان", "هایشان", "هام", "هات", "هاش", "هامون", "هاتون",
    "هاشون", "هاست", "تر", "ترین", "تری", "ترها", "ترهای",
)
private val ENDINGS_AFTER_HE = setOf(
    "ای", "ام", "ات", "اش", "اند", "ایم", "اید", "م", "ت", "ش", "مون", "تون", "شون", "مان", "تان", "شان",
)

/**
 * Writes word parts the Persian way: the speech model puts a full space in "می شود" and "کتاب ها".
 * Joined words keep the time they were spoken at.
 */
fun tidy(words: List<Word>): List<Word> {
    val out = ArrayList<Word>(words.size)
    for (w in words) {
        val word = w.copy(text = w.text.replace('ي', 'ی').replace('ك', 'ک'))
        val last = out.lastOrNull()
        val bare = word.text.trimEnd { it in MARKS }
        val joins = last != null && bare.isNotEmpty() && word.start - last.end < 1f && when {
            last.text in BEFORE_VERBS -> bare.first().isLetter() && bare !in ENDINGS
            !last.text.last().isLetter() -> false
            bare in ENDINGS -> true
            else -> last.text.last() == 'ه' && bare in ENDINGS_AFTER_HE
        }
        if (last != null && joins) {
            val link = if (last.text.last() in NOT_JOINING) "" else HALF_SPACE.toString()
            out[out.lastIndex] = Word(last.text + link + word.text, last.start, word.end)
        } else {
            out.add(word)
        }
    }
    return out
}
