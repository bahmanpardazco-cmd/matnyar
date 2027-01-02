package app.matnyar.work

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.matnyar.App
import app.matnyar.MainActivity
import app.matnyar.R
import app.matnyar.data.Meeting
import app.matnyar.text.clock
import app.matnyar.text.fa

/** The app's notifications. */
class Notices(private val app: App) {
    private val manager = NotificationManagerCompat.from(app)

    init {
        manager.createNotificationChannelsCompat(
            listOf(
                channel(QUIET, NotificationManagerCompat.IMPORTANCE_LOW, "کار در حال انجام"),
                channel(RESULTS, NotificationManagerCompat.IMPORTANCE_DEFAULT, "پایان کار"),
            ),
        )
    }

    private fun channel(id: String, importance: Int, name: String) =
        NotificationChannelCompat.Builder(id, importance).setName(name).build()

    fun working(title: String, progress: Progress?): Notification {
        val text = progress?.stage?.label ?: "آماده‌سازی"
        val percent = progress?.percent ?: -1
        return notice(QUIET, title.ifEmpty { app.getString(R.string.app_name) }, progress?.id)
            .setContentText(if (percent >= 0) "$text، $percent٪".fa() else text)
            .setProgress(100, maxOf(percent, 0), percent < 0)
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply {
                if (progress != null) addAction(0, "توقف", service(WorkService.cancelIntent(app, progress.id), 1))
            }
            .build()
    }

    fun finished(meeting: Meeting, task: Task, problem: String, stopped: Boolean) {
        if (stopped && problem.isEmpty()) return // the user stopped it
        val text = problem.ifEmpty {
            when (task) {
                Task.TRANSCRIBE -> "متن آماده شد"
                Task.SPEAKERS -> "گوینده‌ها از هم جدا شدند"
                Task.MINUTES -> "صورت‌جلسه آماده شد"
            }
        }
        ended(meeting.id, meeting.title, text)
    }

    /** Something ended while the user was not looking; touching the notification opens the meeting. */
    fun ended(meeting: String, title: String, text: String) {
        if (app.visible) return
        show(
            meeting.hashCode(),
            notice(RESULTS, title, meeting).setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setAutoCancel(true).build(),
        )
    }

    fun recording(state: Recording): Notification =
        notice(QUIET, if (state.paused) "ضبط متوقف است" else "در حال ضبط جلسه", null)
            .setContentText(clock(state.seconds))
            .setOngoing(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0, if (state.paused) "ادامه" else "مکث",
                service(RecordService.intent(app, if (state.paused) RecordService.RESUME else RecordService.PAUSE), 2),
            )
            .addAction(0, "پایان ضبط", service(RecordService.intent(app, RecordService.FINISH), 3))
            .build()

    fun update(notice: Notification) = show(WORKING, notice)
    fun updateRecording(notice: Notification) = show(RECORDING, notice)

    private fun show(id: Int, notice: Notification) {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ActivityCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) manager.notify(id, notice)
    }

    private fun notice(channel: String, title: String, meeting: String?): NotificationCompat.Builder {
        val open = Intent(app, MainActivity::class.java).putExtra(MainActivity.MEETING, meeting)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return NotificationCompat.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_notice)
            .setColor(0xFF0F6B5C.toInt())
            .setContentTitle(title)
            .setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(app, meeting.hashCode(), open, FLAGS))
    }

    private fun service(intent: Intent, code: Int) = PendingIntent.getService(app, code, intent, FLAGS)

    companion object {
        const val WORKING = 1
        const val RECORDING = 2
        private const val QUIET = "work"
        private const val RESULTS = "results"
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    }
}
