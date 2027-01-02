package app.matnyar.work

import android.net.Uri
import android.os.Build
import app.matnyar.App
import app.matnyar.audio.Pcm
import app.matnyar.audio.SAMPLE_RATE
import app.matnyar.audio.WHOLE
import app.matnyar.audio.decodeToPcm
import app.matnyar.data.Line
import app.matnyar.data.Meeting
import app.matnyar.data.Mode
import app.matnyar.data.Turn
import app.matnyar.data.Word
import app.matnyar.speech.Engine
import app.matnyar.speech.GoogleEngine
import app.matnyar.speech.Groq
import app.matnyar.speech.GroqEngine
import app.matnyar.speech.OfflineEngine
import app.matnyar.speech.findTurns
import app.matnyar.text.applyCorrections
import app.matnyar.text.fa
import app.matnyar.text.retime
import app.matnyar.text.tidy
import app.matnyar.text.toLines
import java.io.File
import java.io.IOException

private const val PADDING = 0.1f // seconds around a turn that is recognized on its own

/** The steps of turning a recording into text, for the progress display. */
enum class Stage(val label: String) {
    PREPARE("آماده‌سازی مدل‌ها"),
    READ("خواندن فایل صوتی"),
    WRITE("نوشتن متن"),
    SPEAKERS("تشخیص گوینده‌ها"),
    MINUTES("نوشتن صورت‌جلسه"),
}

/** Called often; throws when the user has cancelled. [percent] is negative when unknown. */
fun interface Reporter {
    fun report(stage: Stage, percent: Int, lines: List<Line>?)
}

/** Does the work on one recording. Runs on the worker thread only, one meeting at a time. */
class Transcriber(private val app: App, private val check: () -> Unit, private val reporter: Reporter) {
    private var offline: OfflineEngine? = null

    fun release() {
        offline?.release()
        offline = null
    }

    /** Writes the text, going on after the pieces an earlier run already finished. */
    fun transcribe(meeting: Meeting): List<Line> {
        val engine = engineFor(meeting.mode)
        val file = samplesOf(meeting)
        val corrections = app.corrections.all()
        val notes = app.library.notes(meeting.id)
        val (words, heard) = notes.read().let { (words, heard) -> words.toMutableList() to heard }
        val lines = Pcm(file).use { pcm ->
            fun position(seconds: Float) = ((seconds - meeting.from) * SAMPLE_RATE).toLong().coerceIn(0, pcm.size)
            // Without measured times a word can only be given to a speaker by hearing each turn on its own.
            val turns = if (meeting.split && !engine.timed) turnsOf(meeting, pcm) else null
            val parts = turns?.map { position(it.start - PADDING) to position(it.end + PADDING) } ?: listOf(0L to pcm.size)
            for ((start, to) in parts) {
                var from = start
                while (from < to) {
                    val cut = pcm.cut(from, to, engine.maxSeconds)
                    if (cut.toFloat() / SAMPLE_RATE > heard) {
                        check()
                        val offset = meeting.from + from.toFloat() / SAMPLE_RATE
                        val found = tidy(engine.recognize(pcm.read(from, cut)).map { Word(it.text, it.start + offset, it.end + offset) })
                        val right = retime(found, applyCorrections(found.joinToString(" ") { it.text }, corrections))
                        words += right
                        notes.add(right, cut.toFloat() / SAMPLE_RATE)
                        reporter.report(Stage.WRITE, (cut * 100 / pcm.size).toInt(), toLines(words, turns.orEmpty()))
                    }
                    from = cut
                }
            }
            toLines(words, turns ?: if (meeting.split) turnsOf(meeting, pcm) else emptyList())
        }
        file.delete()
        notes.delete()
        return lines
    }

    /** Tells the speakers apart again, keeping the text with all its corrections. */
    fun splitAgain(meeting: Meeting): List<Line> {
        val file = samplesOf(meeting)
        val turns = Pcm(file).use { turnsOf(meeting, it) }
        file.delete()
        return toLines(meeting.lines.flatMap { it.words }, turns)
    }

    private fun engineFor(mode: Mode): Engine = when (mode) {
        Mode.GROQ -> GroqEngine(groq(), app.corrections.all().values, app.cacheDir)
        Mode.GOOGLE -> if (Build.VERSION.SDK_INT >= 33) GoogleEngine(app) else throw IOException("این حالت اندروید ۱۳ به بالا لازم دارد.")
        Mode.OFFLINE -> offline ?: run {
            reporter.report(Stage.PREPARE, -1, null)
            OfflineEngine(app.models).also { offline = it }
        }
    }

    fun groq() = Groq(app.keys.load() ?: throw IOException("برای این کار اول کلید Groq را در تنظیمات وارد کنید."), check)

    /** Who speaks when, in times of the original recording. */
    private fun turnsOf(meeting: Meeting, pcm: Pcm): List<Turn> {
        reporter.report(Stage.SPEAKERS, 0, null)
        return findTurns(app.models, pcm, meeting.people.takeIf { it > 0 }) { percent ->
            check()
            reporter.report(Stage.SPEAKERS, percent, null)
        }.map { it.copy(start = it.start + meeting.from, end = it.end + meeting.from) }
    }

    /** The chosen part as raw samples, kept in the cache until the work is finished. */
    private fun samplesOf(meeting: Meeting): File {
        val part = if (meeting.from == 0f && meeting.to == 0f) WHOLE else
            (meeting.from * 1_000_000).toLong()..(if (meeting.to > 0) (meeting.to * 1_000_000).toLong() else WHOLE.last)
        val file = File(app.cacheDir, "${meeting.id}-${part.first / 1000}-${part.last / 1000}.pcm")
        if (file.exists()) return file
        app.cacheDir.listFiles { f -> f.name.startsWith(meeting.id) }?.forEach { it.delete() }
        val seconds = (if (meeting.to > 0) meeting.to else meeting.seconds) - meeting.from
        val needed = (seconds * SAMPLE_RATE * 2).toLong()
        if (app.cacheDir.usableSpace < needed + 20_000_000) {
            throw IOException("برای این کار حدود ${(needed / 1_000_000 + 20).toInt().fa()} مگابایت جای خالی لازم است.")
        }
        reporter.report(Stage.READ, 0, null)
        val fresh = File(file.path + ".new")
        decodeToPcm(app, Uri.parse(meeting.audio), part, fresh, check) { done ->
            reporter.report(Stage.READ, if (seconds > 0) (done * 100 / seconds).toInt().coerceAtMost(100) else -1, null)
        }
        if (fresh.length() == 0L) throw IOException("در این فایل صدایی پیدا نشد.")
        fresh.renameTo(file)
        return file
    }
}
