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
    val accentText: Color,
    val isLight: Boolean
)

// Colours are taken 1:1 from the HTML preview (emerald / ember / daylight).
val Ember = Palette(
    name = "Ember",
    bg = Color(0xFF09090B), panel = Color(0xFF141417), panelAlt = Color(0xFF1D1D22),
    line = Color(0xFF2B2B32), text = Color(0xFFFAFAFA), sub = Color(0xFF9A9AA6),
    accent = Color(0xFFF97316), accent2 = Color(0xFFFB923C),
    ok = Color(0xFF4ADE80), bad = Color(0xFFF87171), accentText = Color(0xFF2A1100), isLight = false
)

val Emerald = Palette(
    name = "Emerald",
    bg = Color(0xFF060706), panel = Color(0xFF101310), panelAlt = Color(0xFF161B15),
    line = Color(0xFF232A22), text = Color(0xFFF4F6F3), sub = Color(0xFF8B958A),
    accent = Color(0xFFC6F24E), accent2 = Color(0xFF8FD13F),
    ok = Color(0xFF4ADE80), bad = Color(0xFFF87171), accentText = Color(0xFF06220C), isLight = false
)

val Daylight = Palette(
    name = "Daylight",
    bg = Color(0xFFF3F4F1), panel = Color(0xFFFFFFFF), panelAlt = Color(0xFFECEEE9),
    line = Color(0xFFDCDFD8), text = Color(0xFF12140F), sub = Color(0xFF6B7066),
    accent = Color(0xFF5C8A1F), accent2 = Color(0xFF84AB38),
    ok = Color(0xFF2F9E52), bad = Color(0xFFD64545), accentText = Color(0xFFEEF7DF), isLight = true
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
