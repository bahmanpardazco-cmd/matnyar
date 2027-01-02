package app.matnyar.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Look { SYSTEM, LIGHT, DARK }

/** The user's choices, remembered for the next recording. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val currentLook = MutableStateFlow(named(prefs.getString("look", null), Look.SYSTEM))

    val look: StateFlow<Look> = currentLook
    fun setLook(look: Look) {
        currentLook.value = look
        prefs.edit().putString("look", look.name).apply()
    }

    var mode: Mode
        get() = named(prefs.getString("mode", null), Mode.OFFLINE)
        set(value) = prefs.edit().putString("mode", value.name).apply()

    var split: Boolean
        get() = prefs.getBoolean("split", true)
        set(value) = prefs.edit().putBoolean("split", value).apply()

    /** Whether the app may ask GitHub for a newer version. */
    var updates: Boolean
        get() = prefs.getBoolean("updates", true)
        set(value) = prefs.edit().putBoolean("updates", value).apply()

    var updateChecked: Long
        get() = prefs.getLong("updateChecked", 0)
        set(value) = prefs.edit().putLong("updateChecked", value).apply()
}
