package app.matnyar

import android.app.Activity
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

private const val MIN_PART_MS = 1_000

/** The panel that plays the chosen recording and marks which part of it to transcribe. */
class Player(private val activity: Activity) {
    private val panel = activity.findViewById<View>(R.id.player)
    private val seek = activity.findViewById<SeekBar>(R.id.seek)
    private val position = activity.findViewById<TextView>(R.id.position)
    private val play = activity.findViewById<Button>(R.id.play)
    private val from = activity.findViewById<Button>(R.id.from)
    private val to = activity.findViewById<Button>(R.id.to)
    private val whole = activity.findViewById<Button>(R.id.whole)
    private val handler = Handler(Looper.getMainLooper())
    private var media: MediaPlayer? = null
    private var length = 0 // milliseconds; 0 until the recording is ready
    private var start = 0
    private var end = 0

    /** The marked part in microseconds; open-ended when it reaches the end of the recording. */
    val part: LongRange
        get() = start * 1000L..(if (end < length) end * 1000L else Long.MAX_VALUE / 2)

    init {
        play.setOnClickListener { if (media?.isPlaying == true) pause() else resume() }
        activity.findViewById<View>(R.id.back).setOnClickListener { moveTo(now() - 5_000) }
        activity.findViewById<View>(R.id.forward).setOnClickListener { moveTo(now() + 5_000) }
        from.setOnClickListener { mark(now(), end) }
        to.setOnClickListener { mark(start, now()) }
        whole.setOnClickListener { mark(0, length) }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, fromUser: Boolean) {
                if (fromUser) moveTo(value)
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
    }

    /** Opens a recording. If the phone cannot play it, the panel stays hidden and all of it is used. */
    fun open(uri: Uri) {
        close()
        val player = MediaPlayer()
        media = player
        player.setOnPreparedListener {
            length = maxOf(it.duration, 0)
            if (length < 2 * MIN_PART_MS) return@setOnPreparedListener
            seek.max = length
            mark(0, length)
            panel.visibility = View.VISIBLE
            show()
        }
        player.setOnErrorListener { _, _, _ -> close(); true }
        player.setOnCompletionListener { show() }
        try {
            player.setDataSource(activity, uri)
            player.prepareAsync()
        } catch (e: Exception) {
            close()
        }
    }

    fun pause() {
        media?.takeIf { length > 0 && it.isPlaying }?.pause()
        show()
    }

    fun close() {
        handler.removeCallbacksAndMessages(null)
        media?.release()
        media = null
        length = 0
        start = 0
        end = 0
        panel.visibility = View.GONE
    }

    private fun resume() {
        if (length == 0) return
        media?.start()
        show()
    }

    private fun now() = if (length > 0) media?.currentPosition ?: 0 else 0

    private fun moveTo(ms: Int) {
        if (length == 0) return
        val target = ms.coerceIn(0, length)
        media?.seekTo(target)
        showPosition(target)
    }

    private fun mark(newStart: Int, newEnd: Int) {
        if (newEnd - newStart < MIN_PART_MS) {
            Toast.makeText(activity, R.string.part_wrong, Toast.LENGTH_LONG).show()
            return
        }
        start = newStart
        end = newEnd
        from.text = activity.getString(R.string.part_from, clock(start / 1000))
        to.text = activity.getString(R.string.part_to, clock(end / 1000))
    }

    private fun show() {
        handler.removeCallbacksAndMessages(null)
        if (length == 0) return
        val playing = media?.isPlaying == true
        play.setText(if (playing) R.string.pause else R.string.play)
        showPosition(now())
        if (playing) handler.postDelayed(::show, 250)
    }

    private fun showPosition(ms: Int) {
        seek.progress = ms
        position.text = activity.getString(R.string.position, clock(ms / 1000), clock(length / 1000))
    }
}
