package dev.xstrm.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemeMode(val id: String, val label: String) {
    LIGHT("light", "明亮"),
    DARK("dark", "深色"),
    SYSTEM("system", "跟随系统");

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: LIGHT
    }
}

data class XStreamPalette(
    val isDark: Boolean,
    val ink: Color,
    val panel: Color,
    val accent: Color,
    val muted: Color,
    val divider: Color,
    val loginGlow: Color,
    val artworkGradient: List<Color>,
    val artworkIconTint: Color,
)

private val LightPalette = XStreamPalette(
    isDark = false,
    ink = Color(0xFFF6F8F4),
    panel = Color(0xFFECF1E8),
    accent = Color(0xFF2E6B1E),
    muted = Color(0xFF5A6457),
    divider = Color(0xFFD5DDD0),
    loginGlow = Color(0xFFDDF2C9),
    artworkGradient = listOf(Color(0xFFDCE7D6), Color(0xFFECF1E8), Color(0xFFD8E2E8)),
    artworkIconTint = Color(0xFF2E6B1E).copy(alpha = 0.22f),
)

private val DarkPalette = XStreamPalette(
    isDark = true,
    ink = Color(0xFF101216),
    panel = Color(0xFF1B1E24),
    accent = Color(0xFFB6EE80),
    muted = Color(0xFF9CA4B1),
    divider = Color(0xFF2B3038),
    loginGlow = Color(0xFF253125),
    artworkGradient = listOf(Color(0xFF29332D), Color(0xFF1B1E24), Color(0xFF222935)),
    artworkIconTint = Color.White.copy(alpha = 0.15f),
)

private val LocalPalette = staticCompositionLocalOf { LightPalette }

val Ink: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.ink

val Panel: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.panel

val Accent: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.accent

val Muted: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.muted

val Divider: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.divider

val LoginGlow: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.loginGlow

val ArtworkGradient: List<Color>
    @Composable @ReadOnlyComposable get() = LocalPalette.current.artworkGradient

val ArtworkIconTint: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.artworkIconTint

private val LightColors = lightColorScheme(
    primary = LightPalette.accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4F2B5),
    onPrimaryContainer = Color(0xFF143809),
    secondary = Color(0xFF4C6345),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8E8D0),
    onSecondaryContainer = Color(0xFF172813),
    background = LightPalette.ink,
    surface = LightPalette.ink,
    surfaceVariant = LightPalette.panel,
    onBackground = Color(0xFF161A14),
    onSurface = Color(0xFF161A14),
    onSurfaceVariant = LightPalette.muted,
    outline = LightPalette.divider,
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = DarkPalette.accent,
    onPrimary = DarkPalette.ink,
    primaryContainer = Color(0xFF2C3D24),
    onPrimaryContainer = Color(0xFFD6F7B4),
    secondary = Color(0xFFCAD1C3),
    background = DarkPalette.ink,
    surface = DarkPalette.ink,
    surfaceVariant = DarkPalette.panel,
    onBackground = Color(0xFFF4F5F7),
    onSurface = Color(0xFFF4F5F7),
    onSurfaceVariant = DarkPalette.muted,
    outline = DarkPalette.divider,
    error = Color(0xFFFFB4AB),
)

@Composable
fun XStreamTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    updateSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (isDark) DarkPalette else LightPalette
    val colorScheme = if (isDark) DarkColors else LightColors
    val view = LocalView.current
    if (updateSystemBars && !view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
        }
    }
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = colorScheme, typography = Typography()) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface, content = content)
        }
    }
}
