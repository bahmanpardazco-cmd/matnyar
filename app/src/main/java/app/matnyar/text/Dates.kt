package app.matnyar.text

import android.icu.text.SimpleDateFormat
import android.icu.util.ULocale
import java.util.Date

private fun show(pattern: String, time: Long) =
    SimpleDateFormat(pattern, ULocale("fa_IR@calendar=persian")).format(Date(time)).fa()

/** ۱۲ دی ۱۴۰۵ */
fun day(time: Long): String = show("d MMMM y", time)

/** شنبه ۱۲ دی، ۲۱:۰۵ */
fun dayAndHour(time: Long): String = show("EEEE d MMMM، HH:mm", time)

/** ۲۱:۰۵ */
fun hour(time: Long): String = show("HH:mm", time)
