package app.matnyar.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import app.matnyar.App
import app.matnyar.R
import app.matnyar.data.Meeting
import app.matnyar.minutes.Content
import app.matnyar.minutes.documentOf
import app.matnyar.minutes.formFor
import app.matnyar.minutes.plainText
import app.matnyar.minutes.writePdf
import app.matnyar.minutes.writeWord
import app.matnyar.text.plainText
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Format(val label: String, val ending: String, val type: String) {
    WORD("Word", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    PDF("PDF", "pdf", "application/pdf"),
    TEXT("متن ساده", "txt", "text/plain"),
}

private const val LONGEST_MESSAGE = 100_000 // letters; longer texts are shared as a file

/** Asks what to hand out and in which format, then shares it or saves it on the phone. */
@Composable
fun ExportSheet(app: App, meeting: Meeting, start: Content, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var content by rememberSaveable { mutableStateOf(start) }
    var format by rememberSaveable { mutableStateOf(Format.WORD) }
    val name = fileName(meeting, content, format)

    fun produce(work: suspend () -> Unit) {
        app.scope.launch {
            val problem = try {
                work()
                null
            } catch (e: Exception) {
                "خروجی ساخته نشد: ${e.message}"
            }
            withContext(Dispatchers.Main) {
                if (problem != null) Toast.makeText(app, problem, Toast.LENGTH_LONG).show()
                onDismiss()
            }
        }
    }
    val save = rememberLauncherForActivityResult(remember(format) { ActivityResultContracts.CreateDocument(format.type) }) { target: Uri? ->
        if (target != null) produce {
            app.contentResolver.openOutputStream(target, "wt")!!.use { write(app, meeting, content, format, it) }
            withContext(Dispatchers.Main) { Toast.makeText(app, "ذخیره شد", Toast.LENGTH_SHORT).show() }
        }
    }
    fun saveAs() = try {
        save.launch(name)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(app, "این گوشی برنامه‌ای برای ذخیرهٔ فایل ندارد؛ «اشتراک» را بزنید.", Toast.LENGTH_LONG).show()
    }
    fun share() = produce {
        val text = if (format == Format.TEXT) textOf(meeting, content) else ""
        if (text.isNotEmpty() && text.length < LONGEST_MESSAGE) {
            context.send(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))
        } else {
            val folder = File(app.cacheDir, "share").apply { deleteRecursively(); mkdirs() }
            val file = File(folder, name)
            file.outputStream().use { write(app, meeting, content, format, it) }
            context.shareFile(file, format.type)
        }
    }

    Sheet(onDismiss, "خروجی گرفتن") {
        Choices("چه چیزی؟", Content.entries, content, { it.label }) { content = it }
        Choices("با چه قالبی؟", Format.entries, format, { it.label }) { format = it }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
            OutlinedButton(::saveAs, Modifier.weight(1f).height(48.dp)) { ButtonFace(Icons.Outlined.SaveAlt, "ذخیره در گوشی") }
            Button(::share, Modifier.weight(1f).height(48.dp)) { ButtonFace(Icons.Outlined.Share, "اشتراک") }
        }
    }
}

@Composable
private fun <T> Choices(title: String, all: List<T>, chosen: T, label: (T) -> String, onChoose: (T) -> Unit) {
    Text(title, Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp), style = MaterialTheme.typography.bodyMedium)
    FlowRow(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(8.dp)) {
        for (one in all) FilterChip(one == chosen, { onChoose(one) }, { Text(label(one)) })
    }
}

private fun textOf(meeting: Meeting, content: Content) = listOfNotNull(
    (meeting.minutes ?: formFor(meeting)).plainText().takeIf { content != Content.TRANSCRIPT },
    meeting.plainText().takeIf { content != Content.MINUTES },
).joinToString("\n\n")

private fun write(app: App, meeting: Meeting, content: Content, format: Format, out: OutputStream) {
    when (format) {
        Format.TEXT -> out.write(textOf(meeting, content).toByteArray())
        Format.WORD -> writeWord(documentOf(meeting, content), out)
        Format.PDF -> writePdf(
            documentOf(meeting, content),
            ResourcesCompat.getFont(app, R.font.vazirmatn_regular)!!, ResourcesCompat.getFont(app, R.font.vazirmatn_bold)!!, out,
        )
    }
}

private fun fileName(meeting: Meeting, content: Content, format: Format): String {
    val what = if (content == Content.TRANSCRIPT) "متن" else "صورت‌جلسه"
    return "$what ${meeting.title}".replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().take(80) + "." + format.ending
}

fun Context.shareFile(file: File, type: String) {
    val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
    val intent = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(file.name, uri) // passes the permission on through the chooser
    send(intent)
}

private fun Context.send(intent: Intent) = startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

fun Context.copyText(text: String) {
    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("text", text))
    Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show()
}

fun Context.openLink(link: String) = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
} catch (e: ActivityNotFoundException) {
    copyText(link) // no browser
}
