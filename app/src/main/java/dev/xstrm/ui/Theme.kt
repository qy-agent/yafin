package dev.xstrm.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF101216)
val Panel = Color(0xFF1B1E24)
val Accent = Color(0xFFB6EE80)
val Muted = Color(0xFF9CA4B1)
val Divider = Color(0xFF2B3038)

private val Colors = darkColorScheme(
    primary = Accent, onPrimary = Ink, primaryContainer = Color(0xFF2C3D24),
    secondary = Color(0xFFCAD1C3), background = Ink, surface = Ink,
    surfaceVariant = Panel, onSurface = Color(0xFFF4F5F7), onSurfaceVariant = Muted,
    outline = Divider, error = Color(0xFFFFB4AB),
)

@Composable
fun XStreamTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Typography()) {
        CompositionLocalProvider(LocalContentColor provides Colors.onSurface, content = content)
    }
}
