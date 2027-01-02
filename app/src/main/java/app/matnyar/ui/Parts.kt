package app.matnyar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.matnyar.text.fa
import app.matnyar.work.Progress

/** An icon that is also a button; [label] is read out by screen readers. */
@Composable
fun Action(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, enabled = enabled) { Icon(icon, label) }

@Composable
fun BackAction(onClick: () -> Unit) = Action(Icons.AutoMirrored.Filled.ArrowBack, "بازگشت", onClick = onClick)

/** A question with one confirming answer. */
@Composable
fun Question(title: String, text: String, yes: String, onYes: () -> Unit, onDismiss: () -> Unit, no: String = "انصراف") = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton({ onDismiss(); onYes() }) { Text(yes) } },
    dismissButton = { TextButton(onDismiss) { Text(no) } },
)

/** Asks for a short text. */
@Composable
fun TextQuestion(
    title: String, label: String, start: String, onSave: (String) -> Unit, onDismiss: () -> Unit,
    lines: Int = 1, extra: @Composable ColumnScope.() -> Unit = {},
) {
    var value by remember { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
    val focus = remember { FocusRequester() }
    val save = { onDismiss(); onSave(value.text.trim()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value, { value = it }, Modifier.fillMaxWidth().focusRequester(focus),
                    label = { Text(label) }, singleLine = lines == 1, minLines = lines, maxLines = maxOf(lines, 8),
                    keyboardOptions = KeyboardOptions(imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
                extra()
            }
        },
        confirmButton = { TextButton(save) { Text("ذخیره") } },
        dismissButton = { TextButton(onDismiss) { Text("انصراف") } },
    )
    LaunchedEffect(Unit) { focus.requestFocus() }
}

/** A list of choices that slides up from below. */
@Composable
fun Sheet(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(onDismiss) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp).navigationBarsPadding()) {
        if (title != null) Text(title, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
        content()
    }
}

/** One choice in a [Sheet]. */
@Composable
fun Choice(icon: ImageVector, title: String, text: String? = null, tint: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(24.dp), tint)
    Spacer(Modifier.width(20.dp))
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A message with buttons, standing out from the page. */
@Composable
fun Banner(
    text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, warning: Boolean = false, buttons: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (warning) colors.errorContainer else colors.secondaryContainer,
            contentColor = if (warning) colors.onErrorContainer else colors.onSecondaryContainer,
        ),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)) {
            Row {
                if (icon != null) {
                    Icon(icon, null, Modifier.padding(top = 2.dp).size(20.dp))
                    Spacer(Modifier.width(12.dp))
                }
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { buttons() }
        }
    }
}

/** How far the work has come, in words and as a bar. */
@Composable
fun WorkBar(progress: Progress?, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val percent = progress?.percent ?: -1
    val left = progress?.left
    val time = when {
        left == null -> ""
        left < 60 -> "، کمتر از یک دقیقه مانده"
        else -> "، حدود ${(left + 30) / 60} دقیقه مانده"
    }
    Text(
        when {
            progress == null -> "در صف انتظار"
            progress.stopping -> "در حال توقف…"
            percent < 0 -> "${progress.stage.label}…"
            else -> "${progress.stage.label}: $percent٪$time"
        }.fa(),
        style = MaterialTheme.typography.bodySmall,
    )
    // The dot that marks the end would stand at the beginning, as Material ignores that we go from right to left.
    if (progress != null && percent >= 0) LinearProgressIndicator({ percent / 100f }, Modifier.fillMaxWidth(), drawStopIndicator = {})
    else LinearProgressIndicator(Modifier.fillMaxWidth())
}
