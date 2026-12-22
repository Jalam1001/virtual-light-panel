package io.github.jalam1001.vlp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Same palette as the web app (web/css/app.css).
val Bg = Color(0xFF0D0F12)
val Panel = Color(0xFF161A20)
val Panel2 = Color(0xFF1D222A)
val Line = Color(0xFF2A313B)
val TextMain = Color(0xFFE9EDF2)
val Muted = Color(0xFF9AA5B1)
val Accent = Color(0xFFFFB547)
val AccentInk = Color(0xFF1A1206)
val Warn = Color(0xFFFF8A65)
val Ok = Color(0xFF7FD18B)

private val scheme = darkColorScheme(
    primary = Accent,
    onPrimary = AccentInk,
    primaryContainer = Color(0xFF3A2A10),
    onPrimaryContainer = Color(0xFFFFDDB0),
    secondary = Color(0xFFB9C6D6),
    onSecondary = Color(0xFF111418),
    secondaryContainer = Panel2,
    onSecondaryContainer = TextMain,
    background = Bg,
    onBackground = TextMain,
    surface = Bg,
    onSurface = TextMain,
    surfaceVariant = Panel2,
    onSurfaceVariant = Muted,
    surfaceContainer = Panel,
    surfaceContainerLow = Panel,
    surfaceContainerHigh = Panel2,
    surfaceContainerHighest = Color(0xFF232933),
    outline = Line,
    outlineVariant = Line,
    error = Color(0xFFFF6B5E),
)

// Contrast in the type scale: large titles, regular body, smaller captions.
private val type = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun VlpTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
