package app.matnyar.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Forward5
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Replay5
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.matnyar.App
import app.matnyar.audio.Player
import app.matnyar.audio.measure
import app.matnyar.data.Meeting
import app.matnyar.data.Mode
import app.matnyar.text.clock
import app.matnyar.text.fa
import app.matnyar.work.Task
import app.matnyar.work.WorkService
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A player that lives as long as the screen and falls silent when the app is left. */
@Composable
fun rememberPlayer(audio: String): Player {
    val context = LocalContext.current.applicationContext
    val player = remember(audio) { Player(context, Uri.parse(audio)) }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.pause() }
    return player
}

/** Measures the loudness of the whole recording in the background; the picture grows while it does. */
@Composable
private fun rememberBars(audio: String): FloatArray {
    val context = LocalContext.current.applicationContext
    var bars by remember(audio) { mutableStateOf(FloatArray(0)) }
    LaunchedEffect(audio) {
        launch(Dispatchers.Default) {
            val found = ArrayList<Float>()
            try {
                measure(context, Uri.parse(audio), { if (!isActive) throw CancellationException() }) {
                    found.add(it)
                    if (found.size % 300 == 0) bars = found.toFloatArray()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Without the picture the part can still be chosen with the buttons.
            }
            bars = found.toFloatArray()
        }
    }
    return bars
}

/** Everything to decide before a recording is turned into text. */
@Composable
fun SetupScreen(app: App, meeting: Meeting, back: () -> Unit) {
    val context = LocalContext.current

    val player = rememberPlayer(meeting.audio)
    val seconds = if (player.length > 0) player.length else meeting.seconds
    var title by rememberSaveable { mutableStateOf(meeting.title) }
    var from by rememberSaveable { mutableFloatStateOf(meeting.from) }
    var to by rememberSaveable { mutableFloatStateOf(meeting.to) } // 0: until the end
    var mode by rememberSaveable { mutableStateOf(meeting.mode) }
    var split by rememberSaveable { mutableStateOf(meeting.split) }
    var people by rememberSaveable { mutableStateOf(meeting.people) }
    var afterKey by remember { mutableStateOf<(() -> Unit)?>(null) } // what follows when the key has been entered
    var deleting by remember { mutableStateOf(false) }
    var replacing by remember { mutableStateOf(false) }
    val end = if (to > 0) to else seconds

    // Opened once more for a recording that already has a text: nothing of it is lost until the new one is written.
    val again = meeting.lines.isNotEmpty()
    fun chosen() = meeting.copy(
        title = title.trim().ifEmpty { meeting.title }, seconds = seconds, from = from,
        to = if (to >= seconds) 0f else to, mode = mode, split = split, people = people,
    )
    val leave: () -> Unit = {
        if (again) app.library.update(meeting.id) { app.library.interrupted(this, "") }
        else {
            app.library.update(meeting.id) { chosen() } // to go on with it later
            back()
        }
    }
    BackHandler(onBack = leave)

    fun begin() {
        player.pause()
        app.settings.mode = mode
        app.settings.split = split
        val ready = chosen()
        app.library.forget(meeting.id)
        app.library.update(meeting.id) { ready }
        WorkService.start(app, ready, Task.TRANSCRIBE)
    }

    // Whatever the answer about notifications, the work starts: without one it only runs unseen.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (mode != Mode.GOOGLE || context.may(Manifest.permission.RECORD_AUDIO)) begin()
        else app.say("سرویس گفتار گوشی بدون اجازهٔ میکروفون کار نمی‌کند؛ اجازه بدهید یا روش دیگری را انتخاب کنید.")
    }
    fun start() {
        if (mode == Mode.GROQ && app.keys.load() == null) {
            afterKey = { start() }
            return
        }
        val missing = listOfNotNull(
            Manifest.permission.RECORD_AUDIO.takeIf { mode == Mode.GOOGLE },
            Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 },
        ).filterNot(context::may)
        if (missing.isEmpty()) begin() else permission.launch(missing.toTypedArray())
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("آماده‌سازی") },
                navigationIcon = { BackAction(leave) },
                actions = { Action(Icons.Outlined.Delete, "حذف") { deleting = true } },
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Button(
                    { if (again) replacing = true else start() }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
                ) { Text("شروع تبدیل به متن") }
            }
        },
    ) { inside ->
        Column(
            Modifier.padding(inside).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            OutlinedTextField(
                title, { title = it }, Modifier.fillMaxWidth(), label = { Text("نام جلسه") }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Right),
            )
            PartPicker(player, rememberBars(meeting.audio), seconds, from, end) { newFrom, newTo ->
                from = newFrom
                to = newTo
            }
            ModePicker(app, mode, onKey = { afterKey = {} }) { mode = it }
            SpeakerPicker(split, people, { split = it }, { people = it })
            Spacer(Modifier.height(4.dp))
        }
    }
    afterKey?.let { KeyQuestion(app, it) { afterKey = null } }
    if (replacing) {
        Question(
            "تبدیل دوباره", "متن تازه جای متن فعلی و همهٔ اصلاح‌هایش را می‌گیرد. صورت‌جلسه می‌ماند.", "جایگزین کن", ::start,
            onDismiss = { replacing = false },
        )
    }
    if (deleting) DeleteQuestion(app, meeting) { deleting = false }
}

fun Context.may(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

@Composable
private fun PartPicker(player: Player, bars: FloatArray, seconds: Float, from: Float, to: Float, onPart: (Float, Float) -> Unit) = Card(
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            player.failed -> {
                Text("این گوشی نمی‌تواند این فایل را پخش کند؛ با این حال می‌توانید تبدیل کل آن را امتحان کنید.", style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            !player.ready -> {
                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(24.dp))
                return@Column
            }
        }
        val whole = from <= 0f && to >= seconds
        Text(
            if (whole) "کل صدا تبدیل می‌شود" else "فقط ${clock(to - from)} از صدا تبدیل می‌شود",
            style = MaterialTheme.typography.titleSmall,
        )
        Wave(bars, seconds, { player.position }, from, to, player::seek, onPart)
        Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
            Text(clock(seconds), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Action(Icons.Outlined.Forward5, "۵ ثانیه جلو") { player.seek(player.position + 5) }
            FilledIconButton({ if (player.playing) player.pause() else player.play() }, Modifier.size(56.dp)) {
                Icon(if (player.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (player.playing) "مکث" else "پخش", Modifier.size(32.dp))
            }
            Action(Icons.Outlined.Replay5, "۵ ثانیه عقب") { player.seek(player.position - 5) }
            Row(Modifier.weight(1f), Arrangement.End) { Position(player) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ if (player.position <= to - SHORTEST) onPart(player.position, to) }, Modifier.weight(1f)) { Text("شروع از این‌جا") }
            OutlinedButton({ if (player.position >= from + SHORTEST) onPart(from, player.position) }, Modifier.weight(1f)) { Text("پایان در این‌جا") }
        }
        if (!whole) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                TextButton({ player.play(from, to) }) { Text("پخش بخش انتخاب‌شده") }
                TextButton({ onPart(0f, seconds) }) { Text("انتخاب کل صدا") }
            }
        } else {
            Text(
                "برای انتخاب یک بخش، دسته‌های دو سر موج را بکشید یا همان‌جا که پخش می‌شود دکمه را بزنید.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** On its own, so that only this text is drawn again many times a second. */
@Composable
fun Position(player: Player) = Text(clock(player.position), style = MaterialTheme.typography.bodySmall)

@Composable
private fun ModePicker(app: App, mode: Mode, onKey: () -> Unit, onChange: (Mode) -> Unit) = Column(Modifier.selectableGroup()) {
    Text("روش تبدیل", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Option(Icons.Outlined.PhoneAndroid, "روی همین گوشی", "بدون اینترنت و بدون محدودیت؛ صدا از گوشی بیرون نمی‌رود.", mode == Mode.OFFLINE) {
        onChange(Mode.OFFLINE)
    }
    Option(
        Icons.Outlined.CloudUpload, "آنلاین با سرویس Groq",
        "کار سنگین را سرور انجام می‌دهد؛ صدا به Groq فرستاده می‌شود و کلید رایگان خودتان لازم است.", mode == Mode.GROQ,
    ) { onChange(Mode.GROQ) }
    if (mode == Mode.GROQ) TextButton(onKey, Modifier.padding(start = 40.dp)) { Text(if (app.keys.load() == null) "وارد کردن کلید" else "تغییر کلید") }
    val context = LocalContext.current
    if (remember { Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isRecognitionAvailable(context) }) {
        Option(
            Icons.Outlined.RecordVoiceOver, "گفتار خود گوشی (آزمایشی)",
            "از سرویس گفتار گوگل استفاده می‌کند؛ روی بعضی گوشی‌ها کار نمی‌کند.", mode == Mode.GOOGLE,
        ) { onChange(Mode.GOOGLE) }
    }
}

@Composable
private fun Option(icon: ImageVector, title: String, text: String, selected: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RadioButton(selected, null)
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.width(12.dp))
    Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SpeakerPicker(split: Boolean, people: Int, onSplit: (Boolean) -> Unit, onPeople: (Int) -> Unit) = Column {
    Row(Modifier.fillMaxWidth().toggleable(split, role = Role.Switch, onValueChange = onSplit), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("جدا کردن گوینده‌ها", style = MaterialTheme.typography.titleMedium)
            Text("حرف هر نفر در سطر خودش با نام و زمان", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(split, null)
    }
    if (split) {
        Spacer(Modifier.height(12.dp))
        PeoplePicker(people, onPeople)
    }
}

/** How many people speak; 0 lets the app find out. */
@Composable
fun PeoplePicker(people: Int, onPeople: (Int) -> Unit) = Column {
    Text("چند نفر صحبت می‌کنند؟ اگر ندانید، اپ خودش پیدا می‌کند.", style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (n in listOf(0) + (2..10)) {
            FilterChip(people == n, { onPeople(n) }, { Text(if (n == 0) "نمی‌دانم" else n.fa()) })
        }
    }
}
