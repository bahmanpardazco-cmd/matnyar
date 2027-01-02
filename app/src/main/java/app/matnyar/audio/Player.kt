package app.matnyar.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Plays one recording. Main thread only; the screens watch its state. */
class Player(private val context: Context, uri: Uri) {
    /** False until the recording is open, and for good if the phone cannot play it. */
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set

    /** Seconds. */
    var position by mutableFloatStateOf(0f)
        private set
    var length by mutableFloatStateOf(0f)
        private set
    var speed by mutableFloatStateOf(1f)
        private set

    private val media = MediaPlayer()
    private val handler = Handler(Looper.getMainLooper())
    private val sound = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focus = AudioManager.OnAudioFocusChangeListener { if (it < 0) pause() }
    private var until = Float.MAX_VALUE

    /** Headphones pulled out: a private meeting must not go on over the loudspeaker. */
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = pause()
    }

    init {
        media.setOnPreparedListener {
            length = maxOf(media.duration, 0) / 1000f
            ready = true
        }
        media.setOnErrorListener { _, _, _ ->
            failed = true
            ready = false
            stopped()
            true
        }
        media.setOnCompletionListener {
            position = length
            stopped()
        }
        try {
            media.setDataSource(context, uri)
            media.prepareAsync()
        } catch (e: Exception) {
            failed = true
        }
        context.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
    }

    fun toggle() = if (playing) pause() else play()

    /** Plays from [from] or the current position, up to [until]. */
    @Suppress("DEPRECATION")
    fun play(from: Float? = null, until: Float = Float.MAX_VALUE) {
        if (!ready) return
        if (from != null) seek(from) else if (position >= length - 0.1f) seek(0f)
        this.until = until
        if (sound.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        media.start()
        if (speed != 1f) media.playbackParams = PlaybackParams().setSpeed(speed)
        playing = true
        handler.removeCallbacksAndMessages(null)
        watch()
    }

    fun pause() {
        if (playing) media.pause()
        stopped()
    }

    fun seek(seconds: Float) {
        if (!ready) return
        position = seconds.coerceIn(0f, length)
        until = Float.MAX_VALUE
        media.seekTo((position * 1000).toInt())
    }

    /** Goes round the speeds people use to listen through a meeting. */
    fun nextSpeed() {
        speed = when (speed) {
            1f -> 1.5f
            1.5f -> 2f
            2f -> 0.75f
            else -> 1f
        }
        // Setting it on a paused player would start it.
        if (playing) media.playbackParams = PlaybackParams().setSpeed(speed)
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        context.unregisterReceiver(unplugged)
        stopped()
        media.release()
    }

    private fun watch() {
        if (!playing) return
        position = media.currentPosition / 1000f
        if (position >= until) pause() else handler.postDelayed(::watch, 80)
    }

    @Suppress("DEPRECATION")
    private fun stopped() {
        playing = false
        handler.removeCallbacksAndMessages(null)
        sound.abandonAudioFocus(focus)
    }
}
