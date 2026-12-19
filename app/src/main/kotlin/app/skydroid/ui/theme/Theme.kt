package app.skydroid.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val NightSky = Color(0xFF0A1020)
val NightSurface = Color(0xFF101A30)
val NightVariant = Color(0xFF1B2740)
val SkyAccent = Color(0xFF6EA8FF)
val SkySoft = Color(0xFFB7C4DB)
val WarnAmber = Color(0xFFFFC857)

private val SkyDroidColors = darkColorScheme(
    primary = SkyAccent,
    onPrimary = Color(0xFF06101F),
    primaryContainer = Color(0xFF1B3358),
    onPrimaryContainer = Color(0xFFDDE9FF),
    secondary = Color(0xFF8FB7FF),
    onSecondary = Color(0xFF06101F),
    secondaryContainer = NightVariant,
    onSecondaryContainer = Color(0xFFE8EEFA),
    background = NightSky,
    onBackground = Color(0xFFE8EEFA),
    surface = NightSurface,
    onSurface = Color(0xFFE8EEFA),
    surfaceVariant = NightVariant,
    onSurfaceVariant = SkySoft,
    outline = Color(0xFF2C416B),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3A0907),
)

@Composable
fun SkyDroidTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SkyDroidColors, content = content)
}
