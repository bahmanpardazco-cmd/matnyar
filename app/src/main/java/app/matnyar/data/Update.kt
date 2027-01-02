package app.matnyar.data

import app.matnyar.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

/** A newer version of the app. */
data class Update(val name: String, val number: Int, val link: String)

/** The app is not in a store, so once a day it asks GitHub itself whether there is a newer version. */
class Updates(private val settings: Settings, private val scope: CoroutineScope) {
    private val found = MutableStateFlow<Update?>(null)
    val available: StateFlow<Update?> = found

    fun check() {
        val now = System.currentTimeMillis()
        if (!settings.updates || now - settings.updateChecked < DAY) return
        settings.updateChecked = now
        scope.launch {
            try {
                val c = URL(LATEST).openConnection() as HttpURLConnection
                c.connectTimeout = 15_000
                c.readTimeout = 15_000
                val reply = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                found.value = newer(reply.getString("tag_name"), BuildConfig.VERSION_CODE)
            } catch (e: Exception) {
                // No connection: there will be another day.
            }
        }
    }

    fun dismiss() {
        found.value = null
    }

    companion object {
        const val PROJECT = "https://github.com/bahmanpardazco-cmd/matnyar"
        private const val LATEST = "https://api.github.com/repos/bahmanpardazco-cmd/matnyar/releases/latest"
        private const val DAY = 24 * 60 * 60 * 1000L

        /** Release tags look like v2.0.15; the last number is the version code and only ever grows. */
        fun newer(tag: String, current: Int): Update? {
            val number = tag.substringAfterLast('.').toIntOrNull() ?: return null
            return if (number > current) Update(tag.removePrefix("v"), number, "$PROJECT/releases/latest/download/soorat-jalase.apk") else null
        }
    }
}
