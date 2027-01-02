package app.matnyar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.matnyar.App
import app.matnyar.text.clock
import app.matnyar.work.RecordService

/** A recording in progress. Leaving this screen does not stop it. */
@Composable
fun RecordScreen(app: App, back: () -> Unit) {
    val context = LocalContext.current
    val recording by RecordService.recording.collectAsState()
    val failure by RecordService.failure.collectAsState()
    val levels = remember { mutableStateListOf<Float>() }
    var discarding by remember { mutableStateOf(false) }
    LaunchedEffect(failure) { if (failure != null) back() } // the home screen shows the reason
    LaunchedEffect(recording?.seconds) {
        val now = recording ?: return@LaunchedEffect
        if (!now.paused) levels.add(now.level)
        if (levels.size > BARS) levels.removeAt(0)
    }
    Scaffold(
        topBar = { TopAppBar({ Text("ضبط جلسه") }, navigationIcon = { BackAction(back) }) },
    ) { inside ->
        Column(
            Modifier.padding(inside).fillMaxSize().padding(24.dp),
            Arrangement.spacedBy(24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            val now = recording
            if (now == null) {
                CircularProgressIndicator()
                return@Column
            }
            Text(clock(now.seconds), style = MaterialTheme.typography.displayMedium)
            Text(
                if (now.paused) "مکث" else "در حال ضبط", style = MaterialTheme.typography.titleMedium,
                color = if (now.paused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            val color = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxWidth().height(96.dp)) {
                val step = size.width / BARS
                levels.forEachIndexed { i, level ->
                    val height = maxOf(level * size.height, 3.dp.toPx())
                    val x = size.width - (levels.size - i) * step
                    drawRoundRect(color, Offset(x, (size.height - height) / 2), Size(step * 0.6f, height), CornerRadius(step))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton({ RecordService.send(context, if (now.paused) RecordService.RESUME else RecordService.PAUSE) }, Modifier.size(140.dp, 56.dp)) {
                    ButtonFace(if (now.paused) Icons.Filled.Mic else Icons.Filled.Pause, if (now.paused) "ادامه" else "مکث")
                }
                Button({ RecordService.send(context, RecordService.FINISH) }, Modifier.size(140.dp, 56.dp)) { ButtonFace(Icons.Filled.Stop, "پایان") }
            }
            TextButton({ discarding = true }) { Text("دور انداختن") }
            Text(
                "گوشی را وسط میز و نزدیک گوینده‌ها بگذارید. با خاموش شدن صفحه ضبط ادامه دارد. پیش از ضبط به حاضران خبر بدهید.",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (discarding) {
        Question("دور انداختن ضبط", "صدایی که تا این‌جا ضبط شده پاک می‌شود.", "دور بینداز", { RecordService.send(context, RecordService.DISCARD); back() }, { discarding = false })
    }
}

private const val BARS = 60
