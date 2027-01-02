package app.matnyar.text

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
