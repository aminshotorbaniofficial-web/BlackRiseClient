package ir.blackrise.client

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Immutable
data class Palette(
    val name: String,
    val bg: Color,
    val panel: Color,
    val panelAlt: Color,
    val line: Color,
    val text: Color,
    val sub: Color,
    val accent: Color,
    val accent2: Color,
    val ok: Color,
    val bad: Color,
    val isLight: Boolean
)

val Ember = Palette(
    name = "Ember",
    bg = Color(0xFF08080A), panel = Color(0xFF131316), panelAlt = Color(0xFF1C1C21),
    line = Color(0xFF2A2A31), text = Color(0xFFFAFAFA), sub = Color(0xFF9A9AA6),
    accent = Color(0xFFF97316), accent2 = Color(0xFFFBBF24),
    ok = Color(0xFF22C55E), bad = Color(0xFFEF4444), isLight = false
)

val Emerald = Palette(
    name = "Emerald",
    bg = Color(0xFF050A08), panel = Color(0xFF0D1613), panelAlt = Color(0xFF14211C),
    line = Color(0xFF1F3329), text = Color(0xFFF2FBF7), sub = Color(0xFF8DA89B),
    accent = Color(0xFF10B981), accent2 = Color(0xFF67E8F9),
    ok = Color(0xFF34D399), bad = Color(0xFFEF4444), isLight = false
)

val Daylight = Palette(
    name = "Daylight",
    bg = Color(0xFFF6F6F8), panel = Color(0xFFFFFFFF), panelAlt = Color(0xFFEFEFF3),
    line = Color(0xFFDDDDE4), text = Color(0xFF111114), sub = Color(0xFF6B6B76),
    accent = Color(0xFFEA580C), accent2 = Color(0xFFF59E0B),
    ok = Color(0xFF16A34A), bad = Color(0xFFDC2626), isLight = true
)

val Palettes = listOf(Ember, Emerald, Daylight)

val LocalPalette = staticCompositionLocalOf { Ember }

@Composable
fun BlackRiseTheme(palette: Palette, content: @Composable () -> Unit) {
    val scheme = if (palette.isLight) {
        lightColorScheme(
            background = palette.bg, surface = palette.panel, primary = palette.accent,
            secondary = palette.panelAlt, onBackground = palette.text, onSurface = palette.text
        )
    } else {
        darkColorScheme(
            background = palette.bg, surface = palette.panel, primary = palette.accent,
            secondary = palette.panelAlt, onBackground = palette.text, onSurface = palette.text
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = palette.bg.toArgb()
                window.navigationBarColor = palette.bg.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = palette.isLight
                controller.isAppearanceLightNavigationBars = palette.isLight
            }
        }
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
