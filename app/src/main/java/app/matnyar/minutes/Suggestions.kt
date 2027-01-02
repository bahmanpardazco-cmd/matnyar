package app.matnyar.minutes

import app.matnyar.data.Line
import app.matnyar.text.searchable

private const val AROUND = 12 // words shown before and after a key phrase

/** What people say when something is decided, handed out or left open. */
private val PHRASES = listOf(
    Section.DECISIONS to "قرار شد|مقرر شد|تصویب شد|مصوب شد|تصمیم گرفتیم|تصمیم گرفته شد|تصمیم بر این شد|توافق شد|توافق کردیم|موافقت شد|موافقت کردیم",
    Section.TASKS to "پیگیری کن|پیگیری کنید|پیگیری کنه|پیگیری کند|پیگیری بشه|پیگیری شود|مسئولیت|مسئول این|مهلت|تا آخر هفته|تا پایان هفته|" +
        "تا هفته بعد|تا هفته دیگه|تا فردا|تا شنبه|تا یکشنبه|تا دوشنبه|تا سه شنبه|تا چهارشنبه|تا پنجشنبه|تا آخر ماه|تا پایان ماه|" +
        "انجام بده|انجام بدید|انجام بدین|انجام بدهد|آماده کن|آماده کنید|ارسال کن|ارسال کنید|بفرست|بفرستید",
    Section.OPEN to "جلسه بعد|جلسه بعدی|بعدا بررسی|بررسی کنیم|بررسی بشه|بررسی شود|هنوز مشخص نیست|هنوز معلوم نیست|به نتیجه نرسیدیم|باقی موند|باقی ماند",
).flatMap { (section, phrases) -> phrases.split('|').map { it.split(' ') to section } }

/**
 * Places in the talk that sound like a decision, a task or an open question, found on the phone
 * by key phrases. Only suggestions: the user picks what belongs in the minutes.
 */
fun suggestions(lines: List<Line>): List<Pair<Section, Item>> {
    val out = ArrayList<Pair<Section, Item>>()
    for (line in lines) {
        // Words as the phrases are written: "سه‌شنبه" counts as two.
        val parts = line.words.flatMapIndexed { i, word ->
            word.text.replace('أ', 'ا').replace("ً", "").searchable().split(' ').map { it to i }
        }
        var free = 0 // words before this one are already part of a suggestion
        for (at in parts.indices) {
            val word = parts[at].second
            if (word < free) continue
            val (_, section) = PHRASES.firstOrNull { (phrase, _) ->
                at + phrase.size <= parts.size && phrase.indices.all { parts[at + it].first == phrase[it] }
            } ?: continue
            val from = maxOf(free, word - AROUND)
            free = minOf(line.words.size, word + AROUND)
            val words = line.words.subList(from, free)
            out.add(section to Item(words.joinToString(" ") { it.text }, words.first().start))
        }
    }
    return out
}
