package app.matnyar

import android.app.Application
import app.matnyar.data.Imports
import app.matnyar.data.KeyStorage
import app.matnyar.data.Library
import app.matnyar.data.Settings
import app.matnyar.data.Updates
import app.matnyar.speech.Models
import app.matnyar.text.CorrectionStore
import app.matnyar.work.Notices
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow

/** Everything that lives as long as the app and is shared by its screens and background work. */
class App : Application() {
    val library by lazy { Library(File(filesDir, "meetings").apply { mkdirs() }) }
    val settings by lazy { Settings(this) }
    val keys by lazy { KeyStorage(this) }
    val corrections by lazy { CorrectionStore(this) }
    val models by lazy { Models(this) }
    val notices by lazy { Notices(this) }
    val imports by lazy { Imports(this, library, settings, scope, ::say) }
    val update by lazy { Updates(settings, scope) }

    /** For short work that must not end with the screen that started it. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The meeting that a notification or another app asks to open, until the screen has opened it. */
    val wanted = MutableStateFlow<String?>(null)

    /** Whether the user is looking at the app right now. */
    @Volatile var visible = false

    /** Short messages for the user; the next one waits until the app is open. */
    val messages = Channel<String>(Channel.BUFFERED)

    /** Shows a short message on whatever screen is open. */
    fun say(message: String) {
        messages.trySend(message)
    }
}
