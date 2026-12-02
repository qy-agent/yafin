package dev.yafin.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

enum class ThemeMode(val id: String, val label: String) {
    LIGHT("light", "明亮"),
    DARK("dark", "深色"),
    SYSTEM("system", "跟随系统");

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: LIGHT
    }
}

data class YafinPalette(
    val isDark: Boolean,
    val ink: Color,
    val panel: Color,
    val accent: Color,
    val overlayAccent: Color,
    val muted: Color,
    val divider: Color,
    val loginGlow: Color,
    val artworkGradient: List<Color>,
    val artworkIconTint: Color,
)

private data class ThemeColorSpec(
    val lightPalette: YafinPalette,
    val darkPalette: YafinPalette,
    val lightColors: ColorScheme,
    val darkColors: ColorScheme,
)

private fun buildThemeSpec(
    lightInk: Color,
    lightPanel: Color,
    lightAccent: Color,
    lightMuted: Color,
    lightDivider: Color,
    lightLoginGlow: Color,
    lightArtworkGradient: List<Color>,
    lightPrimaryContainer: Color,
    lightOnPrimaryContainer: Color,
    lightSecondary: Color,
    lightSecondaryContainer: Color,
    lightOnSecondaryContainer: Color,
    lightOnSurface: Color,
    darkAccent: Color,
    darkLoginGlow: Color,
    darkArtworkGradient: List<Color>,
    darkPrimaryContainer: Color,
    darkOnPrimaryContainer: Color,
    darkSecondary: Color,
): ThemeColorSpec {
    val lightPalette = YafinPalette(
        isDark = false,
        ink = lightInk,
        panel = lightPanel,
        accent = lightAccent,
        overlayAccent = darkAccent,
        muted = lightMuted,
        divider = lightDivider,
        loginGlow = lightLoginGlow,
        artworkGradient = lightArtworkGradient,
        artworkIconTint = lightAccent.copy(alpha = 0.22f),
    )
    val darkInk = Color(0xFF101216)
    val darkPanel = Color(0xFF1B1E24)
    val darkMuted = Color(0xFF9CA4B1)
    val darkDivider = Color(0xFF2B3038)
    val darkPalette = YafinPalette(
        isDark = true,
        ink = darkInk,
        panel = darkPanel,
        accent = darkAccent,
        overlayAccent = darkAccent,
        muted = darkMuted,
        divider = darkDivider,
        loginGlow = darkLoginGlow,
        artworkGradient = darkArtworkGradient,
        artworkIconTint = Color.White.copy(alpha = 0.15f),
    )
    val lightColors = lightColorScheme(
        primary = lightAccent,
        onPrimary = Color.White,
        primaryContainer = lightPrimaryContainer,
        onPrimaryContainer = lightOnPrimaryContainer,
        secondary = lightSecondary,
        onSecondary = Color.White,
        secondaryContainer = lightSecondaryContainer,
        onSecondaryContainer = lightOnSecondaryContainer,
        background = lightInk,
        surface = lightInk,
        surfaceVariant = lightPanel,
        surfaceContainerLowest = lightPanel,
        surfaceContainerLow = lightPanel,
        surfaceContainer = lightPanel,
        surfaceContainerHigh = lightPanel,
        surfaceContainerHighest = Color(0xFFEFF1F4),
        onBackground = lightOnSurface,
        onSurface = lightOnSurface,
        onSurfaceVariant = lightMuted,
        outline = lightDivider,
        outlineVariant = lightDivider,
        error = Color(0xFFBA1A1A),
    )
    val darkColors = darkColorScheme(
        primary = darkAccent,
        onPrimary = darkInk,
        primaryContainer = darkPrimaryContainer,
        onPrimaryContainer = darkOnPrimaryContainer,
        secondary = darkSecondary,
        background = darkInk,
        surface = darkInk,
        surfaceVariant = darkPanel,
        surfaceContainerLowest = darkInk,
        surfaceContainerLow = darkPanel,
        surfaceContainer = darkPanel,
        surfaceContainerHigh = Color(0xFF252930),
        surfaceContainerHighest = Color(0xFF30343B),
        onBackground = Color(0xFFF4F5F7),
        onSurface = Color(0xFFF4F5F7),
        onSurfaceVariant = darkMuted,
        outline = darkDivider,
        outlineVariant = darkDivider,
        error = Color(0xFFFFB4AB),
    )
    return ThemeColorSpec(lightPalette, darkPalette, lightColors, darkColors)
}

enum class ThemeColor(
    val id: String,
    val label: String,
    private val spec: ThemeColorSpec,
) {
    GREEN(
        id = "green",
        label = "森绿",
        spec = buildThemeSpec(
            lightInk = Color(0xFFF7F8FA),
            lightPanel = Color.White,
            lightAccent = Color(0xFF2E6B1E),
            lightMuted = Color(0xFF68707C),
            lightDivider = Color(0xFFE2E5EA),
            lightLoginGlow = Color(0xFFDDF2C9),
            lightArtworkGradient = listOf(Color(0xFFDCE7D6), Color(0xFFECF1E8), Color(0xFFD8E2E8)),
            lightPrimaryContainer = Color(0xFFD4F2B5),
            lightOnPrimaryContainer = Color(0xFF143809),
            lightSecondary = Color(0xFF4C6345),
            lightSecondaryContainer = Color(0xFFD8E8D0),
            lightOnSecondaryContainer = Color(0xFF172813),
            lightOnSurface = Color(0xFF1B2028),
            darkAccent = Color(0xFFB6EE80),
            darkLoginGlow = Color(0xFF253125),
            darkArtworkGradient = listOf(Color(0xFF29332D), Color(0xFF1B1E24), Color(0xFF222935)),
            darkPrimaryContainer = Color(0xFF2C3D24),
            darkOnPrimaryContainer = Color(0xFFD6F7B4),
            darkSecondary = Color(0xFFCAD1C3),
        ),
    ),
    BLUE(
        id = "blue",
        label = "海蓝",
        spec = buildThemeSpec(
            lightInk = Color(0xFFF7F8FA),
            lightPanel = Color.White,
            lightAccent = Color(0xFF1D5FA7),
            lightMuted = Color(0xFF68707C),
            lightDivider = Color(0xFFE2E5EA),
            lightLoginGlow = Color(0xFFCEE5FF),
            lightArtworkGradient = listOf(Color(0xFFD6E3F0), Color(0xFFE8EFF6), Color(0xFFDCE4EE)),
            lightPrimaryContainer = Color(0xFFD2E7FF),
            lightOnPrimaryContainer = Color(0xFF082A4F),
            lightSecondary = Color(0xFF485E78),
            lightSecondaryContainer = Color(0xFFD6E3F2),
            lightOnSecondaryContainer = Color(0xFF122336),
            lightOnSurface = Color(0xFF1B2028),
            darkAccent = Color(0xFF8CC8FF),
            darkLoginGlow = Color(0xFF1F2D3D),
            darkArtworkGradient = listOf(Color(0xFF232E3B), Color(0xFF1B1E24), Color(0xFF212835)),
            darkPrimaryContainer = Color(0xFF1E344D),
            darkOnPrimaryContainer = Color(0xFFCBE6FF),
            darkSecondary = Color(0xFFBAC8D8),
        ),
    ),
    PURPLE(
        id = "purple",
        label = "暮紫",
        spec = buildThemeSpec(
            lightInk = Color(0xFFF7F8FA),
            lightPanel = Color.White,
            lightAccent = Color(0xFF6B42B8),
            lightMuted = Color(0xFF68707C),
            lightDivider = Color(0xFFE2E5EA),
            lightLoginGlow = Color(0xFFE3D5FF),
            lightArtworkGradient = listOf(Color(0xFFE2DCF0), Color(0xFFEEEAF6), Color(0xFFE4DFEE)),
            lightPrimaryContainer = Color(0xFFE6DAFF),
            lightOnPrimaryContainer = Color(0xFF281054),
            lightSecondary = Color(0xFF5E5375),
            lightSecondaryContainer = Color(0xFFE3DCF2),
            lightOnSecondaryContainer = Color(0xFF211836),
            lightOnSurface = Color(0xFF1B2028),
            darkAccent = Color(0xFFCBB2FF),
            darkLoginGlow = Color(0xFF2C243D),
            darkArtworkGradient = listOf(Color(0xFF2D273B), Color(0xFF1B1E24), Color(0xFF262336)),
            darkPrimaryContainer = Color(0xFF382A54),
            darkOnPrimaryContainer = Color(0xFFE6DAFF),
            darkSecondary = Color(0xFFC7BED8),
        ),
    ),
    AMBER(
        id = "amber",
        label = "琥珀",
        spec = buildThemeSpec(
            lightInk = Color(0xFFF7F8FA),
            lightPanel = Color.White,
            lightAccent = Color(0xFFA65208),
            lightMuted = Color(0xFF68707C),
            lightDivider = Color(0xFFE2E5EA),
            lightLoginGlow = Color(0xFFFFE3BF),
            lightArtworkGradient = listOf(Color(0xFFEFE1D1), Color(0xFFF4ECE2), Color(0xFFECE3D8)),
            lightPrimaryContainer = Color(0xFFFFE2C2),
            lightOnPrimaryContainer = Color(0xFF451F00),
            lightSecondary = Color(0xFF755A42),
            lightSecondaryContainer = Color(0xFFF0DFCE),
            lightOnSecondaryContainer = Color(0xFF2E1E10),
            lightOnSurface = Color(0xFF1B2028),
            darkAccent = Color(0xFFFFC178),
            darkLoginGlow = Color(0xFF382B1E),
            darkArtworkGradient = listOf(Color(0xFF362B22), Color(0xFF1B1E24), Color(0xFF2C2623)),
            darkPrimaryContainer = Color(0xFF4A331C),
            darkOnPrimaryContainer = Color(0xFFFFE0BD),
            darkSecondary = Color(0xFFD8C7B6),
        ),
    ),
    ROSE(
        id = "rose",
        label = "绯红",
        spec = buildThemeSpec(
            lightInk = Color(0xFFF7F8FA),
            lightPanel = Color.White,
            lightAccent = Color(0xFFBA2D54),
            lightMuted = Color(0xFF68707C),
            lightDivider = Color(0xFFE2E5EA),
            lightLoginGlow = Color(0xFFFFD6E1),
            lightArtworkGradient = listOf(Color(0xFFF0D8E0), Color(0xFFF5E9ED), Color(0xFFEEDEE4)),
            lightPrimaryContainer = Color(0xFFFFD8E2),
            lightOnPrimaryContainer = Color(0xFF4A081D),
            lightSecondary = Color(0xFF784F5B),
            lightSecondaryContainer = Color(0xFFF2DAE1),
            lightOnSecondaryContainer = Color(0xFF30141D),
            lightOnSurface = Color(0xFF1B2028),
            darkAccent = Color(0xFFFF9EB5),
            darkLoginGlow = Color(0xFF3B212A),
            darkArtworkGradient = listOf(Color(0xFF38232B), Color(0xFF1B1E24), Color(0xFF2E222B)),
            darkPrimaryContainer = Color(0xFF4F2433),
            darkOnPrimaryContainer = Color(0xFFFFD8E2),
            darkSecondary = Color(0xFFD9BCC4),
        ),
    ),
    TEAL(
        id = "teal",
        label = "青碧",
        spec = buildThemeSpec(
            lightInk = Color(0xFFF7F8FA),
            lightPanel = Color.White,
            lightAccent = Color(0xFF0E7478),
            lightMuted = Color(0xFF68707C),
            lightDivider = Color(0xFFE2E5EA),
            lightLoginGlow = Color(0xFFC7F2F0),
            lightArtworkGradient = listOf(Color(0xFFD3E7E7), Color(0xFFE6F1F1), Color(0xFFD8E6EA)),
            lightPrimaryContainer = Color(0xFFC7F2F0),
            lightOnPrimaryContainer = Color(0xFF033133),
            lightSecondary = Color(0xFF436667),
            lightSecondaryContainer = Color(0xFFD2E8E8),
            lightOnSecondaryContainer = Color(0xFF10292A),
            lightOnSurface = Color(0xFF1B2028),
            darkAccent = Color(0xFF7BE3E0),
            darkLoginGlow = Color(0xFF1B3233),
            darkArtworkGradient = listOf(Color(0xFF213335), Color(0xFF1B1E24), Color(0xFF202B33)),
            darkPrimaryContainer = Color(0xFF1C4042),
            darkOnPrimaryContainer = Color(0xFFC4F5F3),
            darkSecondary = Color(0xFFB7D1D1),
        ),
    );

    val lightAccent: Color get() = spec.lightPalette.accent
    val darkAccent: Color get() = spec.darkPalette.accent

    fun swatch(isDark: Boolean): Color = if (isDark) darkAccent else lightAccent
    fun palette(isDark: Boolean): YafinPalette = if (isDark) spec.darkPalette else spec.lightPalette
    fun colorScheme(isDark: Boolean): ColorScheme = if (isDark) spec.darkColors else spec.lightColors

    companion object {
        fun fromId(id: String?): ThemeColor = entries.firstOrNull { it.id == id } ?: GREEN
    }
}

private val LocalPalette = staticCompositionLocalOf { ThemeColor.GREEN.palette(isDark = false) }

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
)

val IsDarkTheme: Boolean
    @Composable @ReadOnlyComposable get() = LocalPalette.current.isDark

val Ink: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.ink

val Panel: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.panel

val Accent: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.accent

val OverlayAccent: Color
    @Composable @ReadOnlyComposable get() = LocalPalette.current.overlayAccent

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

@Composable
fun YafinTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    themeColor: ThemeColor = ThemeColor.GREEN,
    updateSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = themeColor.palette(isDark)
    val colorScheme = themeColor.colorScheme(isDark)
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
        MaterialTheme(colorScheme = colorScheme, typography = AppTypography) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface, content = content)
        }
    }
}
