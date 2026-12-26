package ir.blackrise.client

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.StartOffsetType
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------- helpers

/** CSS `color-mix(in srgb, c pct%, transparent)` */
fun Color.a(f: Float): Color = copy(alpha = f)

/** CSS `color-mix(in srgb, c pct%, base)` */
fun mix(c: Color, pct: Float, base: Color): Color = lerp(base, c, pct)

@OptIn(ExperimentalTextApi::class)
val InterFamily = FontFamily(
    listOf(400, 500, 600, 700, 800).map { w ->
        Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)
val VazirFamily = FontFamily(Font(R.font.vazirmatn, FontWeight.Normal))
val LocalAppFont = compositionLocalOf<FontFamily> { InterFamily }
val LocalLang = compositionLocalOf { "EN" }

/** Translates an English UI text when the app language is Persian (exact match, otherwise unchanged). */
@Composable
fun ui(s: String): String = if (LocalLang.current == "FA") FA_UI[s] ?: s else s

/** Material Text that follows the app font and language (use inside dialogs and buttons). */
@Composable
fun AText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    fontStyle: FontStyle? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current
) {
    Text(
        text = ui(text), modifier = modifier, color = color, fontSize = fontSize, fontWeight = fontWeight,
        fontStyle = fontStyle, letterSpacing = letterSpacing, textAlign = textAlign, lineHeight = lineHeight,
        overflow = overflow, softWrap = softWrap, maxLines = maxLines,
        style = style.copy(fontFamily = LocalAppFont.current)
    )
}

@Composable
fun Txt(
    text: String,
    color: Color,
    size: Float,
    weight: FontWeight = FontWeight.Normal,
    spacing: Float = 0f,
    align: TextAlign? = null,
    maxLines: Int = 1,
    tnum: Boolean = false,
    modifier: Modifier = Modifier
) {
    Text(
        text = ui(text),
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
        style = TextStyle(
            fontFamily = LocalAppFont.current,
            fontSize = size.sp,
            fontWeight = weight,
            letterSpacing = spacing.sp,
            lineHeight = (size * 1.35f).sp,
            fontFeatureSettings = if (tnum) "tnum" else null
        )
    )
}

// ---------------------------------------------------------------- icons (SVG paths from the HTML, 24x24 viewBox)

private fun f(v: Float): String = if (v == v.toInt().toFloat()) v.toInt().toString() else v.toString()

private fun circ(cx: Float, cy: Float, r: Float) =
    "M${f(cx - r)} ${f(cy)}a${f(r)} ${f(r)} 0 1 0 ${f(2 * r)} 0a${f(r)} ${f(r)} 0 1 0 ${f(-2 * r)} 0z"

private fun rr(x: Float, y: Float, w: Float, h: Float, r: Float = 0f): String =
    if (r == 0f) "M${f(x)} ${f(y)}h${f(w)}v${f(h)}h${f(-w)}z"
    else "M${f(x + r)} ${f(y)}h${f(w - 2 * r)}a${f(r)} ${f(r)} 0 0 1 ${f(r)} ${f(r)}v${f(h - 2 * r)}" +
        "a${f(r)} ${f(r)} 0 0 1 ${f(-r)} ${f(r)}h${f(-(w - 2 * r))}a${f(r)} ${f(r)} 0 0 1 ${f(-r)} ${f(-r)}" +
        "v${f(-(h - 2 * r))}a${f(r)} ${f(r)} 0 0 1 ${f(r)} ${f(-r)}z"

object Icons24 {
    val pw = listOf("M12 3v9", "M6.5 6.5a7 7 0 1 0 11 0")
    val add = listOf("M12 5v14M5 12h14")
    val paste = listOf(rr(7f, 4f, 10f, 16f, 2f), "M9 4V3a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v1")
    val qr = listOf(
        rr(3f, 3f, 7f, 7f), rr(14f, 3f, 7f, 7f), rr(3f, 14f, 7f, 7f),
        "M14 14h3v3h-3zM19 14h2v2M14 19h2v2M19 19h2v2"
    )
    val refresh = listOf("M4 4v6h6M20 20v-6h-6", "M5.5 9a7 7 0 0 1 12.8-2.5M18.5 15a7 7 0 0 1-12.8 2.5")
    val bolt = listOf("M13 3L4 14h6l-1 7l9-11h-6z")
    val search = listOf(circ(11f, 11f, 7f), "M21 21l-4.3-4.3")
    val folder = listOf("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
    val close = listOf("M6 6l12 12M18 6L6 18")
    val chev = listOf("M9 6l6 6l-6 6")
    val check = listOf("M5 13l4 4L19 7")
    val down = listOf("M12 4v13M6 11l6 6l6-6")
    val up = listOf("M12 20V7M6 13l6-6l6 6")
    val moon = listOf("M20 14.5A8.5 8.5 0 1 1 9.5 4a7 7 0 0 0 10.5 10.5z")
    val house = listOf("M3 11l9-8l9 8", "M5 10v10h14V10")
    val shield = listOf("M12 3L5 6v6c0 5 3 8.5 7 9c4-.5 7-4 7-9V6z")
    val apps = listOf(rr(4f, 4f, 6f, 6f, 1f), rr(14f, 4f, 6f, 6f, 1f), rr(4f, 14f, 6f, 6f, 1f), rr(14f, 14f, 6f, 6f, 1f))
    val link = listOf("M9 15L15 9", "M11 6l1-1a4 4 0 0 1 6 6l-1 1M13 18l-1 1a4 4 0 0 1-6-6l1-1")
    val gauge = listOf("M12 14L16 9", circ(12f, 14f, 1.2f), "M4 18a9 9 0 0 1 16 0")
    val info = listOf(circ(12f, 12f, 9f), "M12 11v5M12 8h.01")
    val cloud = listOf("M7 18a4 4 0 0 1 .4-8a5.5 5.5 0 0 1 10.7 1.6A3.5 3.5 0 0 1 17.5 18z")
    val tune = listOf("M4 7h10M18 7h2M4 17h2M8 17h12", circ(16f, 7f, 2f), circ(6f, 17f, 2f))
    val cpu = listOf(rr(7f, 7f, 10f, 10f, 1f), "M9 3v3M15 3v3M9 18v3M15 18v3M3 9h3M3 15h3M18 9h3M18 15h3")
    val term = listOf("M6 9l4 3l-4 3", "M12 15h6")
    val dns = listOf(circ(12f, 12f, 9f), "M8 12a4 9 0 1 0 8 0a4 9 0 1 0 -8 0z", "M3 12h18")
    val route = listOf(circ(6f, 6f, 2.3f), circ(18f, 18f, 2.3f), "M8 6h7a4 4 0 0 1 4 4v0a4 4 0 0 1-4 4H9")
    val layers = listOf("M12 3l9 5l-9 5l-9-5z", "M3 13l9 5l9-5")
    val split = listOf("M4 7h6M14 7h6M4 17h6M14 17h6", circ(10f, 7f, 1.4f), circ(10f, 17f, 1.4f))
    val eye = listOf("M2 12s4-7 10-7s10 7 10 7s-4 7-10 7s-10-7-10-7z", circ(12f, 12f, 3f))
    val finger = listOf("M12 3a7 7 0 0 0-7 7v3M12 3a7 7 0 0 1 7 7v3M9 21v-4a3 3 0 0 1 6 0v4M6 17v-3a6 6 0 0 1 12 0v3")
    val globe = listOf(circ(12f, 12f, 9f), "M3 12h18M12 3a14 14 0 0 1 0 18a14 14 0 0 1 0-18z")
}

private val pathCache = HashMap<String, Path>()
private fun pathOf(d: String): Path = pathCache.getOrPut(d) { PathParser().parsePathString(d).toPath() }

@Composable
fun SvgIcon(
    paths: List<String>,
    size: Dp,
    color: Color,
    stroke: Float = 2f,
    round: Boolean = false,
    fill: Color? = null,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val k = this.size.width / 24f
        scale(k, Offset.Zero) {
            paths.forEach { d ->
                val p = pathOf(d)
                if (fill != null) drawPath(p, fill)
                drawPath(
                    p, color,
                    style = Stroke(
                        width = stroke,
                        cap = if (round) StrokeCap.Round else StrokeCap.Butt,
                        join = if (round) StrokeJoin.Round else StrokeJoin.Miter
                    )
                )
            }
        }
    }
}

// ---------------------------------------------------------------- backdrop (.blob b1/b2)

@Composable
fun AnimatedBackdrop(status: Status) {
    val p = LocalPalette.current
    val a1 by animateFloatAsState(
        when (status) { Status.IDLE -> 0.12f; Status.CONNECTING -> 0.20f; Status.CONNECTED -> 0.34f },
        tween(900), label = "b1"
    )
    val drift by rememberInfiniteTransition(label = "drift").animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(10000, easing = CubicBezierEasing(.42f, 0f, .58f, 1f)), RepeatMode.Reverse),
        label = "driftV"
    )
    val d = LocalDensity.current.density
    Canvas(Modifier.fillMaxSize()) {
        // b1: 300px at left:10 top:40, drifts (60,30)
        val c1 = Offset((10 + 150 + 60 * drift) * d, (40 + 150 + 30 * drift) * d)
        val r1 = 205f * d
        drawCircle(
            Brush.radialGradient(
                0f to p.accent.a(a1), 0.45f to p.accent.a(a1), 1f to Color.Transparent,
                center = c1, radius = r1
            ), radius = r1, center = c1
        )
        // b2: 260px at right:-50 bottom:30, drifts (-70,-30)
        val c2 = Offset(size.width + (50 - 130 - 70 * drift) * d, size.height + (-30 - 130 - 30 * drift) * d)
        val r2 = 180f * d
        drawCircle(
            Brush.radialGradient(
                0f to p.accent2.a(0.06f), 0.3f to p.accent2.a(0.06f), 1f to Color.Transparent,
                center = c2, radius = r2
            ), radius = r2, center = c2
        )
    }
}

// ---------------------------------------------------------------- card / badge

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 20.dp,
    borderColor: Color = LocalPalette.current.line,
    background: Color = LocalPalette.current.panel,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .clip(shape)
            .background(background)
            .border(1.dp, borderColor, shape)
    ) { content() }
}

fun protocolColor(proto: String, p: Palette): Color {
    val s = proto.lowercase()
    return when {
        s.startsWith("hysteria") || s.startsWith("hy2") -> Color(0xFFC084FC)
        s.startsWith("wireguard") -> Color(0xFF60A5FA)
        s.startsWith("sing") -> Color(0xFF60A5FA)
        else -> p.accent
    }
}

@Composable
fun ProtocolBadge(proto: String) {
    val p = LocalPalette.current
    val c = protocolColor(proto, p)
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(c.a(0.16f))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) { Txt(proto, c, 10.5f, FontWeight.Bold) }
}

// ---------------------------------------------------------------- orb

@Composable
fun ConnectOrb(status: Status, onClick: () -> Unit) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed) 0.94f else 1f, tween(150), label = "press")

    val hazeA by animateFloatAsState(
        when (status) { Status.IDLE -> 0f; Status.CONNECTING -> 0.10f; Status.CONNECTED -> 0.22f },
        tween(500), label = "haze"
    )
    val coreBorder by animateColorAsState(
        when (status) {
            Status.IDLE -> p.line
            Status.CONNECTING -> mix(p.accent2, 0.6f, p.line)
            Status.CONNECTED -> p.accent
        }, tween(500), label = "coreBorder"
    )
    val coreFill by animateColorAsState(
        when (status) {
            Status.IDLE -> p.panel
            Status.CONNECTING -> mix(p.accent, 0.10f, p.panel)
            Status.CONNECTED -> mix(p.accent, 0.16f, p.panel)
        }, tween(500), label = "coreFill"
    )
    val iconColor by animateColorAsState(
        when (status) {
            Status.IDLE -> p.sub
            Status.CONNECTING -> p.accent2
            Status.CONNECTED -> p.accent
        }, tween(500), label = "iconColor"
    )

    Box(
        Modifier
            .size(224.dp)
            .graphicsLayer { scaleX = press; scaleY = press }
            .clickable(interactionSource = src, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        // haze: inset -14px, radial-gradient(circle, ac X%, transparent 70%)
        Canvas(Modifier.size(224.dp)) {
            if (hazeA > 0.001f) {
                val r = 125.dp.toPx()
                drawCircle(
                    Brush.radialGradient(listOf(p.accent.a(hazeA), Color.Transparent), center = center, radius = r),
                    radius = r, center = center
                )
            }
        }

        if (status == Status.CONNECTED) Ripples(p.accent)

        // core (150px, 2.5px border), breathing while idle
        if (status == Status.IDLE) {
            val br by rememberInfiniteTransition(label = "breathe").animateFloat(
                1f, 1.045f,
                infiniteRepeatable(tween(2800, easing = CubicBezierEasing(.42f, 0f, .58f, 1f)), RepeatMode.Reverse),
                label = "br"
            )
            Core(br, coreFill, coreBorder)
        } else {
            Core(1f, coreFill, coreBorder)
        }

        if (status == Status.CONNECTING) {
            val rot by rememberInfiniteTransition(label = "spin").animateFloat(
                0f, 360f, infiniteRepeatable(tween(1150, easing = LinearEasing)), label = "rot"
            )
            Arc(p.accent, rot)
            SvgIcon(Icons24.pw, 46.dp, iconColor, 1.8f, round = true, modifier = Modifier.rotate(rot))
        } else {
            SvgIcon(Icons24.pw, 46.dp, iconColor, 1.8f, round = true)
        }
    }
}

@Composable
private fun Core(scaleV: Float, fill: Color, border: Color) {
    Canvas(Modifier.size(150.dp)) {
        scale(scaleV, center) {
            val r = size.width / 2f
            drawCircle(fill, radius = r, center = center)
            val sw = 2.5.dp.toPx()
            drawCircle(border, radius = r - sw / 2f, center = center, style = Stroke(sw))
        }
    }
}

@Composable
private fun Arc(color: Color, rot: Float) {
    Canvas(Modifier.size(172.dp).rotate(rot)) {
        val sw = 4.dp.toPx()
        val inset = sw / 2f
        val sz = Size(size.width - sw, size.height - sw)
        // border-top-color: ac, border-right-color: ac 40%
        drawArc(color, -135f, 90f, false, Offset(inset, inset), sz, style = Stroke(sw))
        drawArc(color.a(0.4f), -45f, 90f, false, Offset(inset, inset), sz, style = Stroke(sw))
    }
}

@Composable
private fun Ripples(color: Color) {
    val t = rememberInfiniteTransition(label = "rip")
    listOf(0, 1070, 2130).forEach { dl ->
        val prog by t.animateFloat(
            0f, 1f,
            infiniteRepeatable(
                tween(3200, easing = LinearEasing), RepeatMode.Restart,
                initialStartOffset = StartOffset(dl, StartOffsetType.FastForward)
            ),
            label = "ring$dl"
        )
        Canvas(Modifier.size(150.dp)) {
            val k = 1f + 0.55f * prog
            val sw = 1.5.dp.toPx() * k
            val r = size.width / 2f * k - sw / 2f
            drawCircle(color.a(0.35f * (1f - prog)), radius = r, center = center, style = Stroke(sw))
        }
    }
}

// ---------------------------------------------------------------- bottom nav

data class NavItem(val icon: List<String>, val label: String)

@Composable
fun BottomNav(selected: Int, items: List<NavItem>, onSelect: (Int) -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 18.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(p.panel)
                .border(1.dp, p.line, RoundedCornerShape(24.dp))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items.forEachIndexed { i, it ->
                val on = i == selected
                val bg by animateColorAsState(if (on) p.accent.a(0.16f) else Color.Transparent, tween(300), label = "navBg")
                val fg by animateColorAsState(if (on) p.accent else p.sub, tween(300), label = "navFg")
                NavButton(it, bg, fg, Modifier.weight(1f)) { onSelect(i) }
            }
        }
    }
}

@Composable
private fun NavButton(item: NavItem, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClick() }
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        SvgIcon(item.icon, 20.dp, fg, 2f)
        Txt(item.label, fg, 10.5f, FontWeight.Bold)
    }
}

// ---------------------------------------------------------------- toggle (.tg)

@Composable
fun Toggle(on: Boolean) {
    val p = LocalPalette.current
    val bg by animateColorAsState(if (on) p.accent else p.line, tween(250), label = "tgBg")
    val bias by animateFloatAsState(if (on) 1f else -1f, tween(250), label = "tgBias")
    Box(
        Modifier
            .size(width = 44.dp, height = 26.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .padding(3.dp)
    ) {
        Box(
            Modifier
                .align(BiasAlignment(bias, 0f))
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}
