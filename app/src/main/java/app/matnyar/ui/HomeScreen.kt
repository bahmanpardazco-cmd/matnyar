package app.matnyar.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TextSnippet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.matnyar.App
import app.matnyar.data.Meeting
import app.matnyar.data.State
import app.matnyar.data.Update
import app.matnyar.text.clock
import app.matnyar.text.dayAndHour
import app.matnyar.text.fa
import app.matnyar.text.searchable
import app.matnyar.work.RecordService
import app.matnyar.work.WorkService

val AUDIO_TYPES = arrayOf("audio/*", "application/ogg", "video/*")

/** All meetings, and the way to new ones. */
@Composable
fun HomeScreen(app: App, meetings: List<Meeting>?, open: (String) -> Unit, record: () -> Unit, settings: () -> Unit) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var adding by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val importing by app.imports.running.collectAsState()
    val problem by app.imports.problem.collectAsState()
    val recording by RecordService.recording.collectAsState()
    val failure by RecordService.failure.collectAsState()
    val update by app.update.available.collectAsState()

    LaunchedEffect(Unit) { app.update.check() }
    LaunchedEffect(problem) {
        problem?.let {
            app.imports.problem.value = null
            snackbar.showSnackbar(it)
        }
    }
    LaunchedEffect(failure) {
        failure?.let {
            RecordService.failure.value = null
            snackbar.showSnackbar(it)
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { app.imports.choose(it, open) }
    }
    var refused by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers[Manifest.permission.RECORD_AUDIO] == true) {
            RecordService.start(context)
            record()
        } else {
            refused = true
        }
    }
    val chooseFile = { pick.launch(AUDIO_TYPES) }
    val startRecording = {
        if (recording != null) {
            record()
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            RecordService.start(context)
            record()
        } else {
            // The notification carries the buttons to pause and finish a recording from outside the app.
            permission.launch(
                listOfNotNull(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS.takeIf { Build.VERSION.SDK_INT >= 33 })
                    .toTypedArray(),
            )
        }
    }

    Scaffold(
        topBar = {
            if (searching) {
                SearchBar(query, { query = it }, "جست‌وجو در عنوان و متن") {
                    searching = false
                    query = ""
                }
            } else {
                TopAppBar(
                    title = { Text("صورت جلسه") },
                    actions = {
                        if (!meetings.isNullOrEmpty()) Action(Icons.Outlined.Search, "جست‌وجو") { searching = true }
                        Action(Icons.Outlined.Settings, "تنظیمات", onClick = settings)
                    },
                )
            }
        },
        floatingActionButton = {
            if (!meetings.isNullOrEmpty()) {
                ExtendedFloatingActionButton({ Text("جلسهٔ تازه") }, { Icon(Icons.Filled.Add, null) }, { adding = true })
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inside ->
        val shown = remember(meetings, query) {
            val wanted = query.searchable()
            meetings.orEmpty().filter { m ->
                wanted.isEmpty() || wanted in m.title.searchable() || m.lines.any { wanted in it.text.searchable() }
            }
        }
        val direction = LocalLayoutDirection.current
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = inside.calculateStartPadding(direction) + 16.dp, end = inside.calculateEndPadding(direction) + 16.dp,
                top = inside.calculateTopPadding() + 4.dp, bottom = inside.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (importing) item("importing") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("در حال آوردن فایل…", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            recording?.let { item("recording") { RecordingCard(it.paused, record) } }
            update?.let { found -> item("update") { UpdateCard(app, found) } }
            when {
                meetings == null -> item("loading") {
                    Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
                }
                meetings.isEmpty() -> item("welcome") { Welcome(chooseFile, startRecording) }
                shown.isEmpty() -> item("nothing") {
                    Text("چیزی پیدا نشد.", Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center)
                }
                else -> items(shown, { it.id }) { meeting ->
                    MeetingCard(app, meeting, Modifier.animateItem()) { open(meeting.id) }
                }
            }
        }
    }

    if (adding) {
        Sheet({ adding = false }, "جلسهٔ تازه") {
            Choice(Icons.Outlined.AudioFile, "انتخاب فایل", "صدا یا ویدیوی جلسه از حافظهٔ گوشی") {
                adding = false
                chooseFile()
            }
            Choice(Icons.Outlined.Mic, "ضبط جلسه", "ضبط با همین گوشی، حتی با صفحهٔ خاموش") {
                adding = false
                startRecording()
            }
        }
    }
    if (refused) {
        Question(
            "میکروفون", "برای ضبط جلسه باید اجازهٔ میکروفون را در تنظیمات گوشی روشن کنید.", "باز کردن تنظیمات",
            onYes = {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            },
            onDismiss = { refused = false },
        )
    }
}

/** A search field in place of the title. */
@Composable
fun SearchBar(query: String, onChange: (String) -> Unit, hint: String, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    BackHandler(onBack = onClose)
    TopAppBar(
        title = {
            TextField(
                query, onChange, Modifier.fillMaxWidth().focusRequester(focus), placeholder = { Text(hint) }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        },
        navigationIcon = { Action(Icons.Outlined.Close, "بستن جست‌وجو", onClick = onClose) },
    )
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() } // not when coming back to the results
}

@Composable
private fun Welcome(chooseFile: () -> Unit, startRecording: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(Icons.Outlined.GraphicEq, null, Modifier.size(72.dp), MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(16.dp))
    Text("صدای جلسه را به متن و صورت‌جلسه تبدیل کنید", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Spacer(Modifier.height(24.dp))
    Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Step(Icons.Outlined.Mic, "صدا را ضبط کنید یا فایلش را بیاورید", "از حافظهٔ گوشی یا با «اشتراک‌گذاری» از پیام‌رسان‌ها")
        Step(Icons.AutoMirrored.Outlined.TextSnippet, "متن را با نام گوینده‌ها بگیرید", "بدون اینترنت هم کار می‌کند و صدا از گوشی بیرون نمی‌رود")
        Step(Icons.Outlined.TaskAlt, "صورت‌جلسه را تحویل دهید", "خروجی Word و PDF با تصمیم‌ها، کارها و جای امضا")
    }
    Spacer(Modifier.height(32.dp))
    Button(chooseFile, Modifier.fillMaxWidth().height(52.dp)) { ButtonFace(Icons.Outlined.AudioFile, "انتخاب فایل") }
    Spacer(Modifier.height(12.dp))
    OutlinedButton(startRecording, Modifier.fillMaxWidth().height(52.dp)) { ButtonFace(Icons.Outlined.Mic, "ضبط جلسه") }
}

@Composable
private fun Step(icon: ImageVector, title: String, text: String) = Row {
    Icon(icon, null, Modifier.padding(top = 3.dp).size(24.dp), MaterialTheme.colorScheme.primary)
    Spacer(Modifier.width(16.dp))
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ButtonFace(icon: ImageVector, text: String) {
    Icon(icon, null, Modifier.size(20.dp))
    Spacer(Modifier.width(10.dp))
    Text(text)
}

@Composable
private fun RecordingCard(paused: Boolean, open: () -> Unit) =
    Banner(if (paused) "ضبط جلسه متوقف است." else "جلسه در حال ضبط است.", icon = Icons.Outlined.Mic, warning = true) {
        TextButton(open) { Text("نمایش") }
    }

@Composable
private fun UpdateCard(app: App, update: Update) {
    val context = LocalContext.current
    Banner("نسخهٔ تازهٔ اپ آماده است (${update.name}).".fa(), icon = Icons.Outlined.SystemUpdate) {
        TextButton({ app.update.dismiss() }) { Text("بعداً") }
        TextButton({ context.openLink(update.link) }) { Text("دانلود") }
    }
}

@Composable
private fun MeetingCard(app: App, meeting: Meeting, modifier: Modifier, open: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    Card(
        modifier.fillMaxWidth().clickable(onClick = open),
        colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 14.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(meeting.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                Action(Icons.Filled.MoreVert, "گزینه‌ها") { menu = true }
            }
            Column(Modifier.padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val facts = listOfNotNull(
                        dayAndHour(meeting.created),
                        clock(meeting.seconds).takeIf { meeting.seconds > 0 },
                    ).joinToString("  •  ")
                    Text(facts, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (meeting.speakers.size > 1) {
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Outlined.Groups, "تعداد گوینده‌ها", Modifier.size(16.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        Text(meeting.speakers.size.fa(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                when (meeting.state) {
                    State.QUEUED, State.RUNNING -> {
                        val progress by WorkService.progress.collectAsState()
                        WorkBar(progress?.takeIf { it.id == meeting.id })
                    }
                    State.DRAFT -> Badge("آمادهٔ شروع")
                    State.STOPPED -> Badge("نیمه‌تمام", warning = true)
                    State.DONE -> {
                        val start = remember(meeting.lines) { meeting.lines.take(3).joinToString(" ") { it.text } }
                        if (start.isNotEmpty()) {
                            Text(
                                start, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (meeting.minutes != null) Badge("صورت‌جلسه دارد")
                    }
                }
            }
        }
    }
    if (menu) {
        Sheet({ menu = false }, meeting.title) {
            Choice(Icons.Outlined.DriveFileRenameOutline, "تغییر نام") { menu = false; renaming = true }
            Choice(Icons.Outlined.Delete, "حذف", tint = MaterialTheme.colorScheme.error) { menu = false; deleting = true }
        }
    }
    if (renaming) TextQuestion("تغییر نام", "نام جلسه", meeting.title, { new ->
        if (new.isNotEmpty()) app.library.update(meeting.id) { copy(title = new) }
    }, { renaming = false })
    if (deleting) DeleteQuestion(app, meeting) { deleting = false }
}

@Composable
fun DeleteQuestion(app: App, meeting: Meeting, onDismiss: () -> Unit) = Question(
    "حذف جلسه",
    "متن و صورت‌جلسهٔ «${meeting.title}» برای همیشه پاک می‌شود." +
        if (meeting.audio.startsWith("file:")) " صدایی که داخل اپ نگه داشته شده هم پاک می‌شود." else " خود فایل صوتی در گوشی می‌ماند.",
    "حذف",
    onYes = {
        WorkService.cancel(app, meeting.id)
        app.library.delete(meeting.id)
    },
    onDismiss = onDismiss,
)

@Composable
fun Badge(text: String, warning: Boolean = false) = Text(
    text, style = MaterialTheme.typography.labelMedium,
    color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
)
