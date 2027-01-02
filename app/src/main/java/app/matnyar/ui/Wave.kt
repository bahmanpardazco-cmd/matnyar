package app.matnyar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.matnyar.audio.BAR_SECONDS
import app.matnyar.text.clock
import kotlin.math.abs
import kotlin.math.sqrt

/** The shortest part that can be chosen, in seconds. */
const val SHORTEST = 1f

/**
 * The recording as a picture of its loudness. Dragging a handle changes the chosen part,
 * touching anywhere else moves the playing position. Time runs from left to right, as in every player.
 */
@Composable
fun Wave(
    bars: FloatArray, seconds: Float, position: () -> Float, from: Float, to: Float,
    onSeek: (Float) -> Unit, onPart: (from: Float, to: Float) -> Unit, modifier: Modifier = Modifier,
) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    val colors = MaterialTheme.colorScheme
    val part by rememberUpdatedState(from to to)
    val seek by rememberUpdatedState(onSeek)
    val choose by rememberUpdatedState(onPart)
    Canvas(
        modifier.fillMaxWidth().height(96.dp)
            .semantics { contentDescription = "بخش انتخاب‌شده از ${clock(from)} تا ${clock(to)}" }
            .pointerInput(seconds) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun time(x: Float) = (x / size.width).coerceIn(0f, 1f) * seconds
                    fun distance(time: Float) = abs(time / seconds * size.width - down.position.x)
                    val toStart = distance(part.first)
                    val toEnd = distance(part.second)
                    val reach = 28.dp.toPx()
                    val handle = when {
                        minOf(toStart, toEnd) > reach -> 0
                        toStart < toEnd -> -1
                        else -> 1
                    }
                    fun move(x: Float) = when (handle) {
                        -1 -> choose(time(x).coerceAtMost(part.second - SHORTEST).coerceAtLeast(0f), part.second)
                        1 -> choose(part.first, time(x).coerceAtLeast(part.first + SHORTEST).coerceAtMost(seconds))
                        else -> seek(time(x))
                    }
                    if (handle == 0) move(down.position.x)
                    horizontalDrag(down.id) {
                        it.consume()
                        move(it.position.x)
                    }
                }
            },
    ) {
        if (seconds <= 0) return@Canvas
        val step = 4.dp.toPx()
        val width = 2.5.dp.toPx()
        val count = (size.width / step).toInt().coerceAtLeast(1)
        val perBar = seconds / BAR_SECONDS / count
        val loudest = (bars.maxOrNull() ?: 0f).coerceAtLeast(0.02f)
        for (i in 0 until count) {
            val first = (i * perBar).toInt()
            val last = minOf(((i + 1) * perBar).toInt().coerceAtLeast(first + 1), bars.size)
            var peak = 0f
            for (k in first until last) peak = maxOf(peak, bars[k])
            // The square root lets quiet speech show next to loud speech.
            val height = maxOf(size.height * 0.86f * sqrt(peak / loudest), 2.dp.toPx())
            val time = (i + 0.5f) / count * seconds
            drawRoundRect(
                if (time in from..to) colors.primary else colors.outlineVariant,
                Offset(i * step, (size.height - height) / 2), Size(width, height), CornerRadius(width / 2),
            )
        }
        fun x(time: Float) = time / seconds * size.width
        drawRect(colors.primary.copy(alpha = 0.10f), Offset(x(from), 0f), Size(x(to) - x(from), size.height))
        for (edge in listOf(from, to)) {
            val at = x(edge).coerceIn(1.5.dp.toPx(), size.width - 1.5.dp.toPx())
            drawLine(colors.primary, Offset(at, 0f), Offset(at, size.height), 3.dp.toPx())
            drawCircle(colors.primary, 8.dp.toPx(), Offset(at, size.height / 2))
            drawCircle(colors.onPrimary, 3.dp.toPx(), Offset(at, size.height / 2))
        }
        val now = x(position())
        drawLine(colors.tertiary, Offset(now, 0f), Offset(now, size.height), 2.dp.toPx())
    }
}
