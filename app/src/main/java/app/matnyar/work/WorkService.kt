package app.matnyar.work

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.matnyar.App
import app.matnyar.data.Line
import app.matnyar.data.Meeting
import app.matnyar.data.State
import app.matnyar.minutes.assistantOf
import app.matnyar.minutes.writeMinutes
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What is being worked on right now. [left] is an estimate in seconds, null while unknown. */
data class Progress(
    val id: String,
    val stage: Stage,
    val percent: Int = -1,
    val left: Int? = null,
    val lines: List<Line> = emptyList(),
    /** The user has cancelled, but the current step cannot be broken off at once. */
    val stopping: Boolean = false,
)

enum class Task { TRANSCRIBE, SPEAKERS, MINUTES }

/**
 * Works through the queue in the background, so that the app can be left while a long meeting is
 * being written down. Android lets it live because it shows a notification.
 */
class WorkService : Service() {
    private val worker = Executors.newSingleThreadExecutor()
    private val app get() = application as App
    private val transcriber by lazy { Transcriber(app, ::check, ::report) }
    private var started = 0L // when the current stage began, and at how many percent
    private var startedAt = 0
    private var lastNotice = 0L
    private var title = ""
    @Volatile private var closed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android demands the notification within seconds after every start.
        ServiceCompat.startForeground(
            this, Notices.WORKING, app.notices.working(title, current.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        val id = intent?.getStringExtra(ID)
        val task = Task.entries.find { it.name == intent?.action }
        if (intent?.action == CANCEL && id != null) cancel(id)
        worker.execute {
            if (id != null && task != null) run(id, task)
            stopSelf(startId) // does nothing while later starts are waiting
        }
        return START_NOT_STICKY
    }

    /** Android 15 and later stop such work after six hours a day. */
    override fun onTimeout(startId: Int, type: Int) {
        current.value?.let { cancelled[it.id] = "اندروید کار پس‌زمینه را پس از چند ساعت متوقف کرد؛ با «ادامه» از همین‌جا پیش می‌رود." }
        stopSelf()
    }

    override fun onDestroy() {
        closed = true
        current.value?.let { cancelled.putIfAbsent(it.id, "") }
        worker.execute { transcriber.release() }
        worker.shutdown()
        super.onDestroy()
    }

    private fun run(id: String, task: Task) {
        if (closed) return cancel(app, id) // stopped by Android with work still waiting
        val meeting = app.library.get(id) ?: return
        if (!meeting.busy) return // cancelled while it was waiting
        title = meeting.title
        current.value = Progress(id, if (task == Task.MINUTES) Stage.MINUTES else Stage.PREPARE)
        started = SystemClock.elapsedRealtime()
        startedAt = 0
        app.library.update(id) { copy(state = State.RUNNING, problem = "") }
        // Keeps the processor awake when the screen turns off.
        val awake = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "matnyar:work")
        awake.acquire(TimeUnit.HOURS.toMillis(6))
        var problem = ""
        var outcome: (Meeting.() -> Meeting)? = null
        try {
            check()
            when (task) {
                Task.TRANSCRIBE, Task.SPEAKERS -> {
                    val lines = if (task == Task.TRANSCRIBE) transcriber.transcribe(meeting) else transcriber.splitAgain(meeting)
                    if (lines.isEmpty()) problem = "گفتاری در این صدا پیدا نشد."
                    outcome = { copy(state = State.DONE, lines = lines, names = emptyMap()) }
                }
                Task.MINUTES -> {
                    val minutes = writeMinutes(meeting, assistantOf(transcriber.groq())) { report(Stage.MINUTES, it, null) }
                    outcome = { copy(state = State.DONE, minutes = minutes) }
                }
            }
        } catch (e: CancellationException) {
            problem = cancelled[id].orEmpty()
        } catch (e: OutOfMemoryError) {
            problem = "حافظهٔ گوشی کافی نبود؛ برنامه‌های دیگر را ببندید یا بخش کوتاه‌تری را انتخاب کنید."
        } catch (e: Exception) {
            problem = e.message ?: e.javaClass.simpleName
        } finally {
            if (awake.isHeld) awake.release()
        }
        val soFar = current.value?.lines.orEmpty()
        val finish: Meeting.() -> Meeting = outcome ?: {
            if (task == Task.TRANSCRIBE) copy(state = State.STOPPED, lines = soFar.ifEmpty { lines }) else copy(state = State.DONE)
        }
        app.library.update(id) { finish().copy(problem = problem) }
        current.value = null
        cancelled.remove(id)
        if (app.library.get(id) != null) app.notices.finished(meeting, task, problem, stopped = outcome == null)
    }

    private fun check() {
        val id = current.value?.id ?: return
        if (cancelled.containsKey(id)) throw CancellationException()
    }

    private fun report(stage: Stage, percent: Int, lines: List<Line>?) {
        val old = current.value ?: return
        val now = SystemClock.elapsedRealtime()
        if (stage != old.stage) {
            started = now
            startedAt = percent
        } else if (percent == old.percent && lines == null) {
            return
        }
        val spent = (now - started) / 1000f
        val done = percent - startedAt
        val left = if (done >= 3 && spent > 3) (spent * (100 - percent) / done).toInt() else null
        current.value = Progress(old.id, stage, percent, left, lines ?: old.lines, cancelled.containsKey(old.id))
        if (now - lastNotice > 1000) { // Android drops notices that come more often
            lastNotice = now
            app.notices.update(app.notices.working(title, current.value))
        }
    }

    companion object {
        private const val ID = "id"
        private const val CANCEL = "CANCEL"
        private val current = MutableStateFlow<Progress?>(null)

        /** Meetings whose work should stop, with the reason to show. */
        private val cancelled = ConcurrentHashMap<String, String>()

        val progress: StateFlow<Progress?> = current

        /** Puts work on a meeting at the end of the queue. */
        fun start(app: App, meeting: Meeting, task: Task) {
            cancelled.remove(meeting.id)
            app.library.update(meeting.id) { copy(state = State.QUEUED, problem = "") }
            ContextCompat.startForegroundService(app, Intent(app, WorkService::class.java).setAction(task.name).putExtra(ID, meeting.id))
        }

        /** Stops work on a meeting, whether it is running or still waiting. */
        fun cancel(app: App, id: String) {
            if (current.value?.id == id) {
                cancelled[id] = ""
                current.update { it?.copy(stopping = it.id == id) }
            } else {
                app.library.update(id) { if (busy) app.library.interrupted(this, "") else this }
            }
        }

        fun cancelIntent(context: Context, id: String): Intent =
            Intent(context, WorkService::class.java).setAction(CANCEL).putExtra(ID, id)
    }

    private fun cancel(id: String) = cancel(app, id)
}
