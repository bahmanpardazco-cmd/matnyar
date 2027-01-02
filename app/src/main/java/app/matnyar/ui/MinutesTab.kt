package app.matnyar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.matnyar.App
import app.matnyar.audio.Player
import app.matnyar.data.Meeting
import app.matnyar.minutes.Field
import app.matnyar.minutes.Item
import app.matnyar.minutes.Minutes
import app.matnyar.minutes.Section
import app.matnyar.minutes.formFor
import app.matnyar.minutes.suggestions
import app.matnyar.text.clock
import app.matnyar.text.fa
import app.matnyar.work.Task
import app.matnyar.work.WorkService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The minutes while they are open. Changes are saved a moment after the last keystroke. */
class MinutesEditor(private val app: App, private val meeting: Meeting) {
    var form by mutableStateOf(meeting.minutes)
        private set
    private var saving: Job? = null

    fun change(new: Minutes) {
        form = new
        saving?.cancel()
        saving = app.scope.launch {
            delay(400)
            app.library.update(meeting.id) { copy(minutes = new) }
        }
    }

    fun add(section: Section, item: Item) = (form ?: formFor(meeting)).let { change(it.with(section, it[section] + item)) }

    /** Takes over what background work wrote. */
    fun adopt(minutes: Minutes?) {
        if (saving?.isActive != true) form = minutes
    }
}

@Composable
fun MinutesTab(app: App, meeting: Meeting, editor: MinutesEditor, player: Player, modifier: Modifier, export: () -> Unit) {
    var askKey by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val form = editor.form
    val write = { if (app.keys.load() == null) askKey = true else confirm = true }

    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val progress by WorkService.progress.collectAsState()
        if (meeting.busy) {
            WorkBar(progress?.takeIf { it.id == meeting.id })
            TextButton({ WorkService.cancel(app, meeting.id) }, Modifier.align(Alignment.End)) { Text("توقف") }
        } else if (meeting.problem.isNotEmpty()) {
            Banner(meeting.problem, icon = Icons.Outlined.ErrorOutline, warning = true) {
                TextButton({ app.library.update(meeting.id) { copy(problem = "") } }) { Text("باشه") }
            }
        }
        if (form == null) {
            Start(canWrite = !meeting.busy && meeting.lines.isNotEmpty(), write) { editor.change(formFor(meeting)) }
        } else {
            if (form.unchecked) {
                Banner(
                    "این موارد را هوش مصنوعی از روی متن نوشته و ممکن است اشتباه یا جاافتاده داشته باشد. پیش از تحویل بخوانید؛ با زدن روی زمان هر مورد، همان جای صدا پخش می‌شود.",
                    icon = Icons.Outlined.AutoAwesome,
                ) { TextButton({ editor.change(form.copy(unchecked = false)) }) { Text("بازبینی کردم") } }
            }
            Form(form, enabled = !meeting.busy, player, editor::change)
            Suggestions(meeting, form, player, editor)
            Button(export, Modifier.fillMaxWidth().height(52.dp), enabled = !meeting.busy) { ButtonFace(Icons.Outlined.IosShare, "خروجی Word و PDF") }
            if (meeting.lines.isNotEmpty()) {
                TextButton(write, Modifier.fillMaxWidth(), enabled = !meeting.busy) { ButtonFace(Icons.Outlined.AutoAwesome, "نوشتن از روی متن با هوش مصنوعی") }
            }
        }
    }
    if (askKey) KeyQuestion(app, { confirm = true }) { askKey = false }
    if (confirm) {
        Question(
            "نوشتن با هوش مصنوعی",
            "متن گفت‌وگو (نه صدا) برای نوشتن صورت‌جلسه به سرویس Groq فرستاده می‌شود." +
                if (form == null) "" else " موارد فعلی با موارد تازه جایگزین می‌شود؛ مشخصاتی که خودتان پر کرده‌اید می‌ماند.",
            "بفرست و بنویس",
            onYes = {
                val current = meeting.copy(minutes = form)
                app.library.update(meeting.id) { copy(minutes = form) }
                WorkService.start(app, current, Task.MINUTES)
            },
            onDismiss = { confirm = false },
        )
    }
}

@Composable
private fun Start(canWrite: Boolean, write: () -> Unit, empty: () -> Unit) = Column(
    Modifier.fillMaxWidth().padding(vertical = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
) {
    Icon(Icons.Outlined.EditNote, null, Modifier.size(64.dp), MaterialTheme.colorScheme.primary)
    Text("هنوز صورت‌جلسه‌ای ندارید", style = MaterialTheme.typography.titleMedium)
    Text(
        "فرم رسمی با تصمیم‌ها، کارها، مسئول و مهلت. می‌توانید خودتان پر کنید یا بگذارید هوش مصنوعی از روی متن بنویسد.",
        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(4.dp))
    Button(empty, Modifier.fillMaxWidth().height(52.dp)) { ButtonFace(Icons.Outlined.EditNote, "پر کردن فرم (بدون اینترنت)") }
    OutlinedButton(write, Modifier.fillMaxWidth().height(52.dp), enabled = canWrite) { ButtonFace(Icons.Outlined.AutoAwesome, "نوشتن با هوش مصنوعی (آنلاین)") }
}

@Composable
private fun Form(form: Minutes, enabled: Boolean, player: Player, onChange: (Minutes) -> Unit) {
    @Composable
    fun Entry(field: Field, modifier: Modifier = Modifier.fillMaxWidth(), lines: Int = 1) = OutlinedTextField(
        form[field], { onChange(form.with(field, it)) }, modifier, enabled, label = { Text(field.label) },
        placeholder = if (field.hint.isEmpty()) null else ({ Text(field.hint) }), singleLine = lines == 1, minLines = lines,
    )

    @Composable
    fun Pair(first: Field, second: Field) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Entry(first, Modifier.weight(1f))
        Entry(second, Modifier.weight(1f))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Entry(Field.SUBJECT)
        Pair(Field.NUMBER, Field.DATE)
        Pair(Field.TIME, Field.PLACE)
        Pair(Field.CHAIR, Field.SECRETARY)
        Entry(Field.PRESENT, lines = 2)
        Entry(Field.ABSENT)
        Entry(Field.SUMMARY, lines = 3)
    }
    for (section in Section.entries) Items(section, form[section], enabled, player) { onChange(form.with(section, it)) }
    Entry(Field.NEXT)
}

@Composable
private fun Items(section: Section, items: List<Item>, enabled: Boolean, player: Player, onChange: (List<Item>) -> Unit) = Card(
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow),
) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
        Text(section.title, style = MaterialTheme.typography.titleMedium)
        items.forEachIndexed { i, item ->
            fun set(new: Item) = onChange(items.toMutableList().also { it[i] = new })
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    OutlinedTextField(
                        item.text, { set(item.copy(text = it)) }, Modifier.weight(1f), enabled,
                        label = { Text("${section.one} ${i + 1}".fa()) }, textStyle = MaterialTheme.typography.bodyMedium,
                    )
                    IconButton({ onChange(items - item) }, enabled = enabled) {
                        Icon(Icons.Outlined.Close, "حذف ${section.one} ${i + 1}".fa(), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (section == Section.TASKS) {
                    Row(Modifier.padding(end = 48.dp), Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(item.who, { set(item.copy(who = it)) }, Modifier.weight(1f), enabled, label = { Text("مسئول") }, singleLine = true)
                        OutlinedTextField(item.due, { set(item.copy(due = it)) }, Modifier.weight(1f), enabled, label = { Text("مهلت") }, singleLine = true)
                    }
                }
                Time(item, player)
            }
        }
        TextButton({ onChange(items + Item("")) }, enabled = enabled) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("افزودن ${section.one}")
        }
    }
}

/** Where an item was said; touching it plays that moment. */
@Composable
private fun Time(item: Item, player: Player) {
    if (item.at < 0) return
    AssistChip({ player.play(item.at) }, { Text(clock(item.at)) }, leadingIcon = { Icon(Icons.Filled.PlayArrow, "پخش", Modifier.size(18.dp)) })
}

/** Places in the text that sound like decisions or tasks, for picking by hand without the internet. */
@Composable
private fun Suggestions(meeting: Meeting, form: Minutes, player: Player, editor: MinutesEditor) {
    val all by produceState(emptyList<Pair<Section, Item>>(), meeting.lines) {
        value = withContext(Dispatchers.Default) { suggestions(meeting.lines) }
    }
    val used = form.items.values.flatten().map { it.at }.toSet()
    val open = all.filter { it.second.at !in used }
    if (open.isEmpty() || meeting.busy) return
    var shown by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.tertiaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lightbulb, null, Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text("${open.size} جای متن شبیه تصمیم یا کار است".fa(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton({ shown = !shown }) { Text(if (shown) "بستن" else "دیدن") }
            }
            if (shown) for ((section, item) in open.take(MOST_SHOWN)) {
                Column {
                    Text("…${item.text}…", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Time(item, player)
                        for (target in listOf(section) + (listOf(Section.DECISIONS, Section.TASKS) - section)) {
                            TextButton({ editor.add(target, item) }) { Text("+ ${target.one}") }
                        }
                    }
                }
            }
        }
    }
}

private const val MOST_SHOWN = 30
