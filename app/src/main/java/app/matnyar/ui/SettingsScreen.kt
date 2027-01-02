package app.matnyar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.matnyar.App
import app.matnyar.BuildConfig
import app.matnyar.data.Look
import app.matnyar.data.Updates
import app.matnyar.text.fa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything that is not about one meeting. */
@Composable
fun SettingsScreen(app: App, back: () -> Unit) {
    val context = LocalContext.current
    val look by app.settings.look.collectAsState()
    var hasKey by remember { mutableStateOf(app.keys.load() != null) }
    var updates by remember { mutableStateOf(app.settings.updates) }
    var askKey by remember { mutableStateOf(false) }
    var showCorrections by remember { mutableStateOf(false) }
    var showLicences by remember { mutableStateOf(false) }
    Scaffold(topBar = { TopAppBar({ Text("تنظیمات") }, navigationIcon = { BackAction(back) }) }) { inside ->
        Column(
            Modifier.padding(inside).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Group("ظاهر") {
                val labels = listOf(Look.SYSTEM to "مثل گوشی", Look.LIGHT to "روشن", Look.DARK to "تیره")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    labels.forEachIndexed { i, (one, label) ->
                        SegmentedButton(look == one, { app.settings.setLook(one) }, SegmentedButtonDefaults.itemShape(i, labels.size)) { Text(label) }
                    }
                }
            }
            Group("سرویس آنلاین Groq") {
                Explain("فقط برای تبدیل آنلاین و نوشتن صورت‌جلسه با هوش مصنوعی لازم است. کلیدتان رمزشده روی همین گوشی می‌ماند.")
                Row {
                    TextButton({ askKey = true }) { Text(if (hasKey) "تغییر کلید" else "وارد کردن کلید") }
                    if (hasKey) TextButton({ app.keys.clear(); hasKey = false }) { Text("پاک کردن کلید") }
                }
            }
            Group("اصلاح‌های من") {
                Explain("کلمه‌هایی که خواسته‌اید در متن جلسه‌های بعدی هم خودکار درست شوند.")
                TextButton({ showCorrections = true }) { Text("دیدن فهرست") }
            }
            Group("حریم خصوصی") {
                Explain(
                    "• صدا و متن جلسه‌ها فقط روی همین گوشی نگه داشته می‌شوند و با پاک کردن اپ از بین می‌روند؛ از متن‌های مهم خروجی بگیرید.\n" +
                        "• در روش «روی همین گوشی» هیچ صدایی فرستاده نمی‌شود.\n" +
                        "• در روش Groq صدا، و در نوشتن صورت‌جلسه با هوش مصنوعی متن، به سرور Groq فرستاده می‌شود.\n" +
                        "• «گفتار خود گوشی» صدا را به سرویس گفتار گوشی می‌دهد که معمولاً آن را به گوگل می‌فرستد.\n" +
                        "• اپ تبلیغ و آمارگیری ندارد.",
                )
            }
            Group("دربارهٔ اپ") {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(updates, role = Role.Switch) {
                        updates = it
                        app.settings.updates = it
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("خبر دادن نسخهٔ تازه", style = MaterialTheme.typography.bodyLarge)
                        Explain("روزی یک بار از سایت GitHub پرسیده می‌شود.")
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(updates, null)
                }
                Text("نسخهٔ ${BuildConfig.VERSION_NAME}".fa(), style = MaterialTheme.typography.bodyLarge)
                Row {
                    TextButton({ context.openLink(Updates.PROJECT) }) { Text("صفحهٔ اپ در GitHub") }
                    TextButton({ showLicences = true }) { Text("سازنده‌های قطعه‌ها") }
                }
            }
        }
    }
    if (askKey) KeyQuestion(app, { hasKey = true }) { askKey = false }
    if (showCorrections) Corrections(app) { showCorrections = false }
    if (showLicences) Licences(app) { showLicences = false }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    content()
}

@Composable
private fun Explain(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Asks for the user's own Groq key and tells how to get one. */
@Composable
fun KeyQuestion(app: App, onSaved: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var key by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("کلید رایگان Groq") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                Text("۱. سایت Groq را باز کنید و وارد شوید.\n۲. دکمهٔ Create API Key را بزنید.\n۳. کلید را کپی کنید و این‌جا بچسبانید.")
                TextButton({ context.openLink("https://console.groq.com/keys") }) { Text("باز کردن سایت Groq") }
                OutlinedTextField(
                    key, { key = it.trim() }, Modifier.fillMaxWidth(), label = { Text("کلید") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Text(
                    "اگر سایت باز نمی‌شود، این سرویس از شبکهٔ شما در دسترس نیست. روش «روی همین گوشی» به آن نیازی ندارد.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton({
                onDismiss()
                if (app.keys.save(key)) onSaved() else app.say("این گوشی نتوانست کلید را رمزشده نگه دارد؛ کلید ذخیره نشد.")
            }, enabled = key.length >= SHORTEST_KEY) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onDismiss) { Text("انصراف") } },
    )
}

private const val SHORTEST_KEY = 20 // letters; Groq's keys have more than 50

@Composable
private fun Corrections(app: App, onDismiss: () -> Unit) {
    var all by remember { mutableStateOf(app.corrections.all().toList()) }
    Sheet(onDismiss, "اصلاح‌های من") {
        if (all.isEmpty()) {
            Text(
                "هنوز چیزی ذخیره نشده است. وقتی کلمه‌ای را در متن درست می‌کنید، می‌توانید بگویید برای بعد هم به خاطر سپرده شود.",
                Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium,
            )
        }
        for ((wrong, right) in all) {
            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("«$wrong» می‌شود «$right»", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Action(Icons.Outlined.Delete, "حذف اصلاح $wrong") {
                    app.corrections.remove(wrong)
                    all = app.corrections.all().toList()
                }
            }
        }
    }
}

/** Something by other people that the app is made with; [licence] is a file in assets/licenses. */
private class Part(val name: String, val use: String, val licence: String)

private val PARTS = listOf(
    Part("Shenava Koochik v1.0", "مدل تبدیل گفتار فارسی به متن، کار Reza2kn، این‌جا فشرده‌شده به ۸ بیت، Apache-2.0", "apache-2.0"),
    Part("sherpa-onnx", "کتابخانهٔ اجرای مدل‌ها، Apache-2.0", "apache-2.0"),
    Part("ONNX Runtime", "کتابخانهٔ اجرای مدل‌ها، MIT", "onnxruntime"),
    Part("pyannote segmentation 3.0", "مدل پیدا کردن زمان حرف زدن هر نفر، MIT", "pyannote"),
    Part("WeSpeaker CAM++", "مدل شناختن صدای هر نفر، آموزش‌دیده با VoxCeleb، CC BY 4.0", "cc-by-4.0"),
    Part("وزیرمتن", "قلم فارسی، کار صابر راستی‌کردار، OFL 1.1", "vazirmatn"),
    Part("Kotlin، Jetpack Compose و AndroidX", "ابزار ساخت صفحه‌ها، Apache-2.0", "apache-2.0"),
)

@Composable
private fun Licences(app: App, onDismiss: () -> Unit) {
    var open by remember { mutableStateOf<Part?>(null) }
    Sheet(onDismiss, "ساخته شده با کمک این پروژه‌های آزاد") {
        for (part in PARTS) {
            Choice(Icons.Outlined.Description, part.name, part.use) { open = part }
        }
    }
    open?.let { part ->
        val text by produceState("", part) {
            value = withContext(Dispatchers.IO) { app.assets.open("licenses/${part.licence}.txt").bufferedReader().use { it.readText() } }
        }
        AlertDialog(
            onDismissRequest = { open = null },
            title = { Text(part.name) },
            text = { Text(text, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall) },
            confirmButton = { TextButton({ open = null }) { Text("بستن") } },
        )
    }
}
