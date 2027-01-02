package app.matnyar.work

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.matnyar.App
import app.matnyar.audio.lengthOf
import app.matnyar.data.Library
import app.matnyar.data.Meeting
import app.matnyar.text.dayAndHour
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** A recording being made; [level] is how loud it is right now, 0..1. */
data class Recording(val id: String, val seconds: Float = 0f, val paused: Boolean = false, val level: Float = 0f)

private const val ROOM = 30_000_000L // bytes that must stay free; a minute of recording takes less than one million

/** Records a meeting. Goes on with the screen off or another app open, with a notification. */
class RecordService : Service() {
    private val app get() = application as App
    private val handler = Handler(Looper.getMainLooper())
    private var recorder: MediaRecorder? = null
    private var began = 0L
    private var since = 0L // when recording last went on
    private var before = 0L // milliseconds recorded until then

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> if (recorder == null) start()
            PAUSE -> pause(true)
            RESUME -> pause(false)
            FINISH -> finish(keep = true)
            DISCARD -> finish(keep = false)
        }
        if (recorder == null) stopSelf()
        return START_NOT_STICKY
    }

    private fun start() {
        val state = Recording(app.library.newId())
        ServiceCompat.startForeground(
            this, Notices.RECORDING, app.notices.recording(state),
            if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
        )
        if (app.filesDir.usableSpace < ROOM) return ended("ضبط شروع نشد؛ گوشی جای خالی ندارد.")
        @Suppress("DEPRECATION")
        val fresh = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
        try {
            fresh.setAudioSource(MediaRecorder.AudioSource.MIC)
            // A plain stream of frames: still playable if the phone dies in the middle of the meeting.
            fresh.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            fresh.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            fresh.setAudioChannels(1)
            fresh.setAudioSamplingRate(44_100)
            fresh.setAudioEncodingBitRate(96_000)
            fresh.setOutputFile(fileOf(state.id).path)
            fresh.setOnErrorListener { _, _, _ -> finish(keep = true, "ضبط قطع شد؛ صدای تا آن‌جا نگه داشته شده است.") }
            fresh.prepare()
            fresh.start()
        } catch (e: Exception) {
            fresh.release()
            app.library.folder(state.id).deleteRecursively()
            return ended("ضبط شروع نشد؛ شاید برنامهٔ دیگری از میکروفون استفاده می‌کند.")
        }
        recorder = fresh
        began = System.currentTimeMillis()
        since = SystemClock.elapsedRealtime()
        before = 0
        current.value = state
        tick()
    }

    private fun tick() {
        val state = current.value ?: return
        val seconds = (before + if (state.paused) 0 else SystemClock.elapsedRealtime() - since) / 1000f
        val level = if (state.paused) 0f else sqrt((recorder?.maxAmplitude ?: 0) / 32767f)
        current.value = state.copy(seconds = seconds, level = level)
        if (seconds.toInt() != state.seconds.toInt()) {
            if (app.filesDir.usableSpace < ROOM) return finish(keep = true, "ضبط تمام شد، چون جای خالی گوشی کم شد.")
            app.notices.updateRecording(app.notices.recording(current.value!!))
        }
        handler.postDelayed(::tick, 100)
    }

    private fun pause(paused: Boolean) {
        val state = current.value ?: return
        if (state.paused == paused) return
        val now = SystemClock.elapsedRealtime()
        if (paused) {
            recorder?.pause()
            before += now - since
        } else {
            recorder?.resume()
            since = now
        }
        current.value = state.copy(paused = paused, level = 0f)
        app.notices.updateRecording(app.notices.recording(current.value!!))
    }

    /** Ends the recording; [why] is for the user when it was not their own decision. */
    private fun finish(keep: Boolean, why: String? = null) {
        val id = current.value?.id ?: return
        handler.removeCallbacksAndMessages(null)
        try {
            recorder?.stop()
        } catch (e: RuntimeException) {
            // Stopped before the first sound, or after a fault. What has been written by then can be played.
        }
        recorder?.release()
        recorder = null
        current.value = null
        val file = fileOf(id)
        if (keep && file.length() > 0) {
            val app = app
            val created = began
            app.scope.launch {
                val uri = Uri.fromFile(file)
                app.library.add(
                    Meeting(
                        id, "جلسهٔ ${dayAndHour(created)}", created, uri.toString(), seconds = lengthOf(app, uri),
                        mode = app.settings.mode, split = app.settings.split,
                    ),
                )
                app.library.ready()
                finished.value = id
                if (why != null) app.notices.ended(id, "ضبط جلسه", why)
            }
            why?.let(app::say)
        } else {
            app.library.folder(id).deleteRecursively()
            ended(why ?: "چیزی ضبط نشد.".takeIf { keep })
        }
        stopSelf()
    }

    /** There is no recording to show; [why] is for the user. */
    private fun ended(why: String?) {
        why?.let(app::say)
        finished.value = ""
    }

    override fun onDestroy() {
        finish(keep = true)
        super.onDestroy()
    }

    private fun fileOf(id: String) = File(app.library.folder(id), Library.RECORDING)

    companion object {
        const val START = "START"
        const val PAUSE = "PAUSE"
        const val RESUME = "RESUME"
        const val FINISH = "FINISH"
        const val DISCARD = "DISCARD"
        private val current = MutableStateFlow<Recording?>(null)

        /** The recording being made, null when there is none. */
        val recording: StateFlow<Recording?> = current

        /** The meeting of the recording that just ended, empty if nothing came of it; the screen sets it back to null. */
        val finished = MutableStateFlow<String?>(null)

        fun intent(context: Context, action: String): Intent = Intent(context, RecordService::class.java).setAction(action)
        fun start(context: Context) = ContextCompat.startForegroundService(context, intent(context, START))
        fun send(context: Context, action: String) {
            context.startService(intent(context, action))
        }
    }
}
