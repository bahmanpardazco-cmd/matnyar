package app.matnyar

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import app.matnyar.ui.AppTheme
import app.matnyar.ui.Screens

class MainActivity : ComponentActivity() {
    private val app get() = application as App

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Opened from the list of recent apps, Android hands over the old intent once more.
        val again = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (state == null && !again) handle(intent)
        setContent {
            val look by app.settings.look.collectAsState()
            AppTheme(look) { Screens(app) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        app.visible = true
    }

    override fun onStop() {
        app.visible = false
        super.onStop()
    }

    /** Opens the meeting of a notification, or a recording that another app shares or opens with us. */
    private fun handle(intent: Intent) {
        intent.getStringExtra(MEETING)?.let { app.wanted.value = it }
        val shared = when (intent.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            Intent.ACTION_VIEW -> intent.data
            else -> null
        } ?: return
        app.imports.copy(shared) { app.wanted.value = it } // Android may have made a new screen by then
    }

    companion object {
        const val MEETING = "meeting"
    }
}
