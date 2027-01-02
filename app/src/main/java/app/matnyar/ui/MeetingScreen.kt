package app.matnyar.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.matnyar.App
import app.matnyar.audio.Player
import app.matnyar.data.Line
import app.matnyar.data.Meeting
import app.matnyar.data.State
import app.matnyar.minutes.Content
import app.matnyar.minutes.Item
import app.matnyar.minutes.Section
import app.matnyar.text.applyCorrections
import app.matnyar.text.clock
import app.matnyar.text.countWord
import app.matnyar.text.edited
import app.matnyar.text.fa
import app.matnyar.text.plainText
import app.matnyar.text.replacements
import app.matnyar.text.searchable
import app.matnyar.work.Task
import app.matnyar.work.WorkService
import java.io.File
import kotlinx.coroutines.launch

/** What is open on top of the meeting. */
private sealed interface Popup {
    data object Menu : Popup
    data object Rename : Popup
    data object Delete : Popup
    data object Again : Popup
    data object Split : Popup
    data class Export(val content: Content) : Popup
    data class OfLine(val line: Line) : Popup
    data class Edit(val line: Line) : Popup
    data class Corrections(val words: List<Pair<String, String>>) : Popup
    data class Speaker(val line: Line) : Popup
    data class Name(val speaker: Int) : Popup
}

/** The text of a meeting and its minutes, with the recording at hand. */
@Composable
fun MeetingScreen(app: App, meeting: Meeting, back: () -> Unit) {
    val context = LocalContext.current
    val player = rememberPlayer(meeting.audio)
    val editor = remember(meeting.id) { MinutesEditor(app, meeting) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var popup by remember { mutableStateOf<Popup?>(null) }
    val close = { popup = null }
    LaunchedEffect(meeting.busy) { if (!meeting.busy) editor.adopt(meeting.minutes) }

    Scaffold(
        topBar = {
            Column {
                if (searching) {
                    SearchBar(query, { query = it }, "جست‌وجو در این متن") {
                        searching = false
                        query = ""
                    }
                } else {
                    TopAppBar(
                        title = { Text(meeting.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        navigationIcon = { BackAction(back) },
                        actions = {
                            if (tab == 0 && meeting.lines.isNotEmpty()) Action(Icons.Outlined.Search, "جست‌وجو") { searching = true }
                            Action(Icons.Outlined.IosShare, "خروجی", enabled = !meeting.busy && (meeting.lines.isNotEmpty() || editor.form != null)) {
                                popup = Popup.Export(if (tab == 0) Content.TRANSCRIPT else Content.MINUTES)
                            }
                            Action(Icons.Filled.MoreVert, "گزینه‌ها") { popup = Popup.Menu }
                        },
                    )
                }
                PrimaryTabRow(tab) {
                    Tab(tab == 0, { tab = 0 }, text = { Text("متن") })
                    Tab(tab == 1, { tab = 1; searching = false; query = "" }, text = { Text("صورت‌جلسه") })
                }
            }
        },
        bottomBar = { if (player.ready) PlayerBar(player) else if (player.failed) NoSound() },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { inside ->
        if (tab == 0) TextTab(app, meeting, player, query, Modifier.padding(inside)) { popup = it }
        else MinutesTab(app, meeting, editor, player, Modifier.padding(inside)) { popup = Popup.Export(Content.MINUTES) }
    }

    fun change(line: Line, new: Line?) = app.library.update(meeting.id) {
        copy(lines = lines.mapNotNull { if (it.id == line.id) new else it })
    }

    when (val p = popup) {
        null -> {}
        Popup.Menu -> Sheet(close, meeting.title) {
            Choice(Icons.Outlined.DriveFileRenameOutline, "تغییر نام") { popup = Popup.Rename }
            if (meeting.state == State.DONE && meeting.lines.isNotEmpty()) {
                Choice(Icons.Outlined.Groups, "جدا کردن دوبارهٔ گوینده‌ها", "اگر تعداد گوینده‌ها درست نیست؛ متن دست نمی‌خورد") { popup = Popup.Split }
            }
            if (!meeting.busy) {
                Choice(Icons.Outlined.Replay, "تبدیل دوباره", "با روش دیگر یا بخش دیگری از صدا") { popup = Popup.Again }
            }
            if (meeting.audio.startsWith("file:")) {
                Choice(Icons.AutoMirrored.Outlined.VolumeUp, "اشتراک فایل صوتی") {
                    close()
                    shareAudio(context, app, meeting)
                }
            }
            Choice(Icons.Outlined.Delete, "حذف", tint = MaterialTheme.colorScheme.error) { popup = Popup.Delete }
        }
        Popup.Rename -> TextQuestion("تغییر نام", "نام جلسه", meeting.title, { new ->
            if (new.isNotEmpty()) app.library.update(meeting.id) { copy(title = new) }
        }, close)
        Popup.Delete -> DeleteQuestion(app, meeting, close)
        Popup.Again -> Question(
            "تبدیل دوباره", "متن فعلی با همهٔ اصلاح‌هایش کنار گذاشته و از نو ساخته می‌شود. صورت‌جلسه می‌ماند.", "ادامه",
            onYes = {
                app.library.forget(meeting.id)
                app.library.update(meeting.id) { copy(state = State.DRAFT, lines = emptyList(), names = emptyMap(), problem = "") }
            },
            onDismiss = close,
        )
        Popup.Split -> SplitQuestion(meeting, close) { people ->
            val changed = meeting.copy(people = people, split = true)
            app.library.update(meeting.id) { copy(people = people, split = true) }
            WorkService.start(app, changed, Task.SPEAKERS)
        }
        is Popup.Export -> ExportSheet(app, meeting.copy(minutes = editor.form), p.content, close)
        is Popup.OfLine -> Sheet(close) {
            Choice(Icons.Outlined.Edit, "ویرایش متن") { popup = Popup.Edit(p.line) }
            Choice(Icons.Outlined.Person, "تغییر گوینده") { popup = Popup.Speaker(p.line) }
            Choice(Icons.Outlined.ContentCopy, "کپی") {
                close()
                context.copyText(p.line.text)
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(
                "افزودن به صورت‌جلسه", Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(Modifier.padding(horizontal = 24.dp), Arrangement.spacedBy(8.dp)) {
                for (section in listOf(Section.DECISIONS, Section.TASKS, Section.TALKS, Section.OPEN)) {
                    AssistChip({
                        close()
                        editor.add(section, Item(p.line.text, p.line.start))
                        scope.launch { snackbar.showSnackbar("به «${section.title}» اضافه شد") }
                    }, { Text(section.one) }, leadingIcon = { Icon(Icons.Outlined.TaskAlt, null, Modifier.size(18.dp)) })
                }
            }
        }
        is Popup.Edit -> TextQuestion("ویرایش متن", "متن", p.line.text, { new ->
            change(p.line, p.line.edited(new))
            val words = replacements(p.line.text, new)
            if (words.isNotEmpty()) popup = Popup.Corrections(words)
        }, close, lines = 4)
        is Popup.Corrections -> CorrectionQuestion(app, meeting, p.words, close)
        is Popup.Speaker -> SpeakerSheet(meeting, close) { speaker -> change(p.line, p.line.copy(speaker = speaker)) }
        is Popup.Name -> TextQuestion("نام گوینده", meeting.nameOf(p.speaker), meeting.names[p.speaker].orEmpty(), { name ->
            app.library.update(meeting.id) { named(p.speaker, name) }
        }, close)
    }
}

/** Gives a speaker a name; two speakers with the same name are the same person. */
private fun Meeting.named(speaker: Int, name: String): Meeting {
    if (name.isEmpty()) return copy(names = names - speaker)
    val same = names.entries.find { it.value == name && it.key != speaker }?.key ?: return copy(names = names + (speaker to name))
    return copy(names = names - speaker, lines = lines.map { if (it.speaker == speaker) it.copy(speaker = same) else it })
}

private fun shareAudio(context: android.content.Context, app: App, meeting: Meeting) {
    val file = File(Uri.parse(meeting.audio).path ?: return)
    context.shareFile(file, if (file.extension == "aac") "audio/aac" else app.contentResolver.getType(Uri.parse(meeting.audio)) ?: "audio/*")
}

@Composable
private fun TextTab(app: App, meeting: Meeting, player: Player, query: String, modifier: Modifier, show: (Popup) -> Unit) {
    val progress by WorkService.progress.collectAsState()
    val work = progress?.takeIf { it.id == meeting.id }
    val all = work?.lines?.ifEmpty { null } ?: meeting.lines
    val wanted = query.searchable()
    val lines = remember(all, wanted) { if (wanted.isEmpty()) all else all.filter { wanted in it.text.searchable() } }
    val list = rememberLazyListState()
    val current by remember(lines) {
        derivedStateOf { if (player.position == 0f) -1 else lines.indexOfLast { it.start <= player.position + 0.05f } }
    }
    LaunchedEffect(current) {
        // Follow the sound, but not against the user's own scrolling.
        if (!player.playing || current < 0 || list.isScrollInProgress) return@LaunchedEffect
        val visible = list.layoutInfo.visibleItemsInfo
        if (visible.none { it.key == lines[current].id }) list.animateScrollToItem(current + HEADERS)
    }
    LazyColumn(modifier.fillMaxSize(), list, PaddingValues(bottom = 24.dp)) {
        item("state") { StateBanner(app, meeting, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) }
        item("speakers") { if (!meeting.busy && meeting.speakers.isNotEmpty()) Speakers(meeting, show) }
        items(lines, { it.id }) { line ->
            LineRow(
                meeting, line, wanted, playing = lines.getOrNull(current)?.id == line.id,
                onClick = { player.play(line.start) },
                onMore = { show(Popup.OfLine(line)) }.takeIf { meeting.state == State.DONE },
            )
        }
    }
}

private const val HEADERS = 2 // items of the list before the first line

@Composable
private fun StateBanner(app: App, meeting: Meeting, modifier: Modifier) {
    val progress by WorkService.progress.collectAsState()
    when {
        meeting.busy -> Column(modifier) {
            WorkBar(progress?.takeIf { it.id == meeting.id })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "می‌توانید از اپ بیرون بروید؛ کار ادامه پیدا می‌کند.", Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton({ WorkService.cancel(app, meeting.id) }) { Text("توقف") }
            }
        }
        meeting.state == State.STOPPED -> Banner(
            meeting.problem.ifEmpty { "تبدیل نیمه‌تمام ماند." }, modifier, Icons.Outlined.ErrorOutline, warning = meeting.problem.isNotEmpty(),
        ) {
            if (meeting.lines.isNotEmpty()) {
                TextButton({
                    app.library.forget(meeting.id)
                    app.library.update(meeting.id) { copy(state = State.DONE, problem = "") }
                }) { Text("همین متن کافی است") }
            }
            TextButton({ WorkService.start(app, meeting, Task.TRANSCRIBE) }) { Text("ادامه") }
        }
        meeting.problem.isNotEmpty() -> Banner(meeting.problem, modifier, Icons.Outlined.ErrorOutline, warning = true) {
            TextButton({ app.library.update(meeting.id) { copy(problem = "") } }) { Text("باشه") }
        }
    }
}

@Composable
private fun Speakers(meeting: Meeting, show: (Popup) -> Unit) = Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (speaker in meeting.speakers) {
            AssistChip(
                { show(Popup.Name(speaker)) }, { Text(meeting.nameOf(speaker)) },
                leadingIcon = { Box(Modifier.size(12.dp).background(speakerColor(speaker), CircleShape)) },
                trailingIcon = { Icon(Icons.Outlined.Edit, "نام‌گذاری", Modifier.size(16.dp)) },
            )
        }
    }
    if (meeting.names.isEmpty()) {
        Text(
            "برای نام‌گذاری، روی هر گوینده بزنید.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LineRow(meeting: Meeting, line: Line, wanted: String, playing: Boolean, onClick: () -> Unit, onMore: (() -> Unit)?) {
    val color = speakerColor(line.speaker)
    val background = if (playing) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    Column(
        Modifier.fillMaxWidth().background(background)
            .combinedClickable(onClickLabel = "پخش از این‌جا", onLongClickLabel = "گزینه‌ها", onLongClick = onMore, onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (line.speaker > 0) {
                Text(meeting.nameOf(line.speaker), color = color, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(10.dp))
            }
            Text(clock(line.start), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onMore != null) {
                IconButton(onMore, Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.MoreHoriz, "گزینه‌های این سطر", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val mark = MaterialTheme.colorScheme.tertiaryContainer
        val text = remember(line, wanted) {
            buildAnnotatedString {
                append(line.text)
                if (wanted.isNotEmpty()) {
                    // Searching ignores half-spaces and letter forms, which are all one letter long.
                    val plain = line.text.replace('ي', 'ی').replace('ك', 'ک').replace('\u200c', ' ').lowercase()
                    var at = plain.indexOf(wanted)
                    while (at >= 0) {
                        addStyle(SpanStyle(background = mark), at, at + wanted.length)
                        at = plain.indexOf(wanted, at + wanted.length)
                    }
                }
            }
        }
        Text(text, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

/** Play, position and speed. Runs from left to right, as in every player. */
@Composable
private fun PlayerBar(player: Player) = Surface(shadowElevation = 8.dp) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ player.toggle() }) {
                Icon(if (player.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (player.playing) "مکث" else "پخش", Modifier.size(32.dp))
            }
            Position(player)
            PositionSlider(player, Modifier.weight(1f).padding(horizontal = 8.dp))
            Text(clock(player.length), style = MaterialTheme.typography.bodySmall)
            val speed = player.speed.toString().removeSuffix(".0").replace('.', '٫').fa() + "×"
            TextButton({ player.nextSpeed() }) { Text(speed, Modifier.semantics { contentDescription = "سرعت پخش $speed" }) }
        }
    }
}

/** The text stays useful when the recording was moved or deleted outside the app. */
@Composable
private fun NoSound() = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Text(
        "فایل صوتی این جلسه در دسترس نیست؛ شاید جابه‌جا یا پاک شده است.",
        Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun PositionSlider(player: Player, modifier: Modifier) {
    var dragged by remember { mutableFloatStateOf(-1f) } // the sound jumps when the finger is lifted
    Slider(
        if (dragged >= 0) dragged else player.position, { dragged = it }, modifier, valueRange = 0f..maxOf(player.length, 1f),
        onValueChangeFinished = {
            player.seek(dragged)
            dragged = -1f
        },
    )
}

/** After an edit: where else the corrected words should be put right. */
@Composable
private fun CorrectionQuestion(app: App, meeting: Meeting, words: List<Pair<String, String>>, onDismiss: () -> Unit) {
    val text = remember { meeting.lines.joinToString("\n") { it.text } }
    val everywhere = remember { mutableStateMapOf<String, Boolean>() }
    val remembered = remember { mutableStateMapOf<String, Boolean>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("این اصلاح جای دیگری هم لازم است؟") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(words) { (wrong, right) ->
                    Column {
                        Text("«$wrong» شد «$right»", style = MaterialTheme.typography.titleSmall)
                        val count = remember { countWord(text, wrong) }
                        if (count > 0) Tick("در بقیهٔ این متن هم درست شود (${count.fa()} جای دیگر)", everywhere[wrong] == true) { everywhere[wrong] = it }
                        Tick("برای جلسه‌های بعدی هم به خاطر بسپار", remembered[wrong] == true) { remembered[wrong] = it }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                onDismiss()
                words.filter { remembered[it.first] == true }.forEach { (wrong, right) -> app.corrections.save(wrong, right) }
                val wanted = words.filter { everywhere[it.first] == true }.toMap()
                if (wanted.isNotEmpty()) app.library.update(meeting.id) {
                    copy(lines = lines.mapNotNull { line ->
                        val fixed = applyCorrections(line.text, wanted)
                        if (fixed == line.text) line else line.edited(fixed)
                    })
                }
            }) { Text("تأیید") }
        },
        dismissButton = { TextButton(onDismiss) { Text("فقط همین‌جا") } },
    )
}

@Composable
private fun Tick(text: String, checked: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).toggleable(checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Checkbox(checked, null)
    Spacer(Modifier.width(10.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun SpeakerSheet(meeting: Meeting, onDismiss: () -> Unit, onChoose: (Int) -> Unit) = Sheet(onDismiss, "این سطر را چه کسی گفته؟") {
    for (speaker in meeting.speakers) {
        Choice(Icons.Outlined.Person, meeting.nameOf(speaker), tint = speakerColor(speaker)) {
            onDismiss()
            onChoose(speaker)
        }
    }
    Choice(Icons.Outlined.PersonAdd, "گویندهٔ تازه") {
        onDismiss()
        onChoose((meeting.speakers.maxOrNull() ?: 0) + 1)
    }
}

@Composable
private fun SplitQuestion(meeting: Meeting, onDismiss: () -> Unit, onStart: (Int) -> Unit) {
    var people by remember { mutableIntStateOf(meeting.people) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("جدا کردن دوبارهٔ گوینده‌ها") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PeoplePicker(people) { people = it }
                Text(
                    "متن و اصلاح‌هایش می‌ماند؛ نام گوینده‌ها را باید دوباره وارد کنید.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton({ onDismiss(); onStart(people) }) { Text("شروع") } },
        dismissButton = { TextButton(onDismiss) { Text("انصراف") } },
    )
}
