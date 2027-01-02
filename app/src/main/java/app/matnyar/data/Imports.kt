package app.matnyar.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import app.matnyar.audio.lengthOf
import app.matnyar.text.dayAndHour
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Makes a new meeting from a recording the user chose or another app sent. */
class Imports(
    private val context: Context, private val library: Library, private val settings: Settings,
    private val scope: CoroutineScope, private val say: (String) -> Unit,
) {
    /** Whether a file is being brought in right now. */
    val running = MutableStateFlow(false)


    /** A file chosen from the phone stays where it is: we are allowed to keep reading it. */
    fun choose(uri: Uri, onReady: (String) -> Unit) = bring(onReady) { id ->
        val audio = try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            uri
        } catch (e: SecurityException) {
            copyOf(id, uri) // this storage gives no lasting permission
        }
        audio to uri
    }

    /** A file from another app is copied, because its permission ends with this visit. */
    fun copy(uri: Uri, onReady: (String) -> Unit) = bring(onReady) { copyOf(it, uri) to uri }

    /** Gives back the permission to read a file when no meeting needs it any more; Android grants only so many. */
    fun letGo(audio: String) {
        if (library.meetings.value.orEmpty().any { it.audio == audio }) return
        try {
            context.contentResolver.releasePersistableUriPermission(Uri.parse(audio), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // It was a copy of ours, or the phone took the permission back before.
        }
    }

    private fun bring(onReady: (String) -> Unit, fetch: (id: String) -> Pair<Uri, Uri>) {
        scope.launch {
            running.value = true
            val id = library.newId()
            try {
                library.ready() // the archive clears away folders it does not know while it is being read
                val (audio, source) = fetch(id)
                val now = System.currentTimeMillis()
                val title = nameOf(source)?.substringBeforeLast('.')?.trim().orEmpty().ifEmpty { "جلسهٔ ${dayAndHour(now)}" }
                library.add(
                    Meeting(
                        id, title, changedAt(source) ?: now, audio.toString(), lengthOf(context, audio),
                        mode = settings.mode, split = settings.split,
                    ),
                )
                library.ready() // the screen looks for the meeting right away
                withContext(Dispatchers.Main) { onReady(id) }
            } catch (e: Exception) {
                library.folder(id).deleteRecursively()
                say("این فایل باز نشد؛ شاید اجازهٔ خواندنش نیست یا جای خالی گوشی کم است.")
            } finally {
                running.value = false
            }
        }
    }

    private fun copyOf(id: String, uri: Uri): Uri {
        val type = context.contentResolver.getType(uri)
        val ending = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: nameOf(uri)?.substringAfterLast('.', "") ?: ""
        val target = File(library.folder(id), "audio.$ending")
        (context.contentResolver.openInputStream(uri) ?: throw IOException("empty")).use { input ->
            target.outputStream().use { input.copyTo(it, 1 shl 16) }
        }
        return Uri.fromFile(target)
    }

    private fun nameOf(uri: Uri): String? = ask(uri, OpenableColumns.DISPLAY_NAME) ?: uri.lastPathSegment?.substringAfterLast('/')

    /** When the recording was last written, which is normally when the meeting ended. */
    private fun changedAt(uri: Uri): Long? = ask(uri, "last_modified")?.toLongOrNull()?.takeIf { it > 0 }

    private fun ask(uri: Uri, column: String): String? = try {
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use {
            if (it.moveToFirst() && it.columnCount > 0) it.getString(0) else null
        }
    } catch (e: RuntimeException) {
        null // some apps share files without answering questions about them
    }
}
