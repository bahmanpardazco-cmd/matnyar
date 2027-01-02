package app.matnyar.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import app.matnyar.R
import app.matnyar.data.Look

private val Light = lightColorScheme(
    primary = Color(0xFF0F6B5C), onPrimary = Color.White,
    primaryContainer = Color(0xFFA3F2DD), onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF4A635C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE8DF), onSecondaryContainer = Color(0xFF06201A),
    tertiary = Color(0xFF426277), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFC7E7FF), onTertiaryContainer = Color(0xFF001E2D),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5FBF7), onBackground = Color(0xFF171D1B),
    surface = Color(0xFFF5FBF7), onSurface = Color(0xFF171D1B),
    surfaceVariant = Color(0xFFDBE5E0), onSurfaceVariant = Color(0xFF3F4945),
    outline = Color(0xFF6F7975), outlineVariant = Color(0xFFBFC9C4),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEFF5F1),
    surfaceContainer = Color(0xFFE9EFEB), surfaceContainerHigh = Color(0xFFE3EAE6), surfaceContainerHighest = Color(0xFFDEE4E0),
    inverseSurface = Color(0xFF2B3230), inverseOnSurface = Color(0xFFECF2EE), inversePrimary = Color(0xFF87D6C2),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF87D6C2), onPrimary = Color(0xFF00382E),
    primaryContainer = Color(0xFF005144), onPrimaryContainer = Color(0xFFA3F2DD),
    secondary = Color(0xFFB1CCC3), onSecondary = Color(0xFF1C352F),
    secondaryContainer = Color(0xFF334B45), onSecondaryContainer = Color(0xFFCDE8DF),
    tertiary = Color(0xFFAACBE3), onTertiary = Color(0xFF103447),
    tertiaryContainer = Color(0xFF2A4A5E), onTertiaryContainer = Color(0xFFC7E7FF),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1513), onBackground = Color(0xFFDEE4E0),
    surface = Color(0xFF0F1513), onSurface = Color(0xFFDEE4E0),
    surfaceVariant = Color(0xFF3F4945), onSurfaceVariant = Color(0xFFBFC9C4),
    outline = Color(0xFF89938F), outlineVariant = Color(0xFF3F4945),
    surfaceContainerLowest = Color(0xFF0A0F0E), surfaceContainerLow = Color(0xFF171D1B),
    surfaceContainer = Color(0xFF1B211F), surfaceContainerHigh = Color(0xFF252B29), surfaceContainerHighest = Color(0xFF303634),
    inverseSurface = Color(0xFFDEE4E0), inverseOnSurface = Color(0xFF2B3230), inversePrimary = Color(0xFF0F6B5C),
)

/** One colour per speaker, readable on the background of the theme. */
private val LightSpeakers = listOf(0xFF0F6B5C, 0xFF9A4600, 0xFF2B5BB5, 0xFF9C2F7C, 0xFF5E6400, 0xFF6A49B8, 0xFFB3261E, 0xFF3E6473).map { Color(it) }
private val DarkSpeakers = listOf(0xFF87D6C2, 0xFFFFB68A, 0xFFAFC6FF, 0xFFFFADE0, 0xFFC8CE5A, 0xFFCFBCFF, 0xFFFFB4AB, 0xFFA6CDDF).map { Color(it) }
private val LocalSpeakers = staticCompositionLocalOf { LightSpeakers }

@Composable
fun speakerColor(speaker: Int): Color =
    if (speaker == 0) MaterialTheme.colorScheme.onSurfaceVariant else LocalSpeakers.current.let { it[(speaker - 1) % it.size] }

private val Vazirmatn = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
    fontFamily = Vazirmatn, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
    letterSpacing = 0.sp, // Material's default spacing would tear joined Persian letters apart
    textDirection = TextDirection.ContentOrRtl,
)

/** Names stand on the right even when they are in Latin letters, as file names often are. */
private fun TextStyle.ofTitles() = copy(textAlign = TextAlign.Right)

private val Type = Typography(
    headlineSmall = text(23, 36, FontWeight.Bold),
    titleLarge = text(20, 32, FontWeight.Bold).ofTitles(),
    titleMedium = text(16, 27, FontWeight.Medium).ofTitles(),
    titleSmall = text(14, 24, FontWeight.Medium).ofTitles(),
    bodyLarge = text(16, 30),
    bodyMedium = text(14, 25),
    bodySmall = text(12, 21),
    labelLarge = text(14, 22, FontWeight.Medium),
    labelMedium = text(12, 19, FontWeight.Medium),
    labelSmall = text(11, 17, FontWeight.Medium),
    displayLarge = text(56, 80), displayMedium = text(44, 64), displaySmall = text(36, 54),
    headlineLarge = text(30, 46, FontWeight.Bold), headlineMedium = text(26, 40, FontWeight.Bold),
)

@Composable
fun AppTheme(look: Look, content: @Composable () -> Unit) {
    val dark = when (look) {
        Look.SYSTEM -> isSystemInDarkTheme()
        Look.LIGHT -> false
        Look.DARK -> true
    }
    val activity = LocalContext.current as? ComponentActivity
    LaunchedEffect(dark) {
        val clear = Color.Transparent.toArgb()
        val bars = SystemBarStyle.auto(clear, clear) { dark }
        activity?.enableEdgeToEdge(bars, bars)
    }
    // The app is Persian, whatever language the phone is set to.
    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalSpeakers provides if (dark) DarkSpeakers else LightSpeakers,
    ) {
        MaterialTheme(if (dark) Dark else Light, typography = Type, content = content)
    }
}
