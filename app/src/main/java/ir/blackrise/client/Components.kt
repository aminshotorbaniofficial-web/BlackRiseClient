package ir.blackrise.client

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Slowly drifting colour blobs behind the whole app; intensity follows the connection state. */
@Composable
fun AnimatedBackdrop(status: Status) {
    val p = LocalPalette.current
    val inf = rememberInfiniteTransition(label = "bg")
    val t by inf.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Restart),
        label = "t"
    )
    val base = when (status) {
        Status.IDLE -> 0.10f
        Status.CONNECTING -> 0.18f
        Status.CONNECTED -> 0.30f
    }
    val glow by animateFloatAsState(
        targetValue = if (p.isLight) base * 0.6f else base,
        animationSpec = tween(900), label = "glow"
    )
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val a = (t * 2f * PI.toFloat())
        val c1 = Offset(w * (0.5f + 0.35f * sin(a)), h * (0.28f + 0.05f * cos(a)))
        val c2 = Offset(w * (0.5f + 0.40f * cos(a)), h * (0.82f + 0.05f * sin(a)))
        drawCircle(
            brush = Brush.radialGradient(listOf(p.accent.copy(alpha = glow), Color.Transparent), center = c1, radius = w * 0.95f),
            radius = w * 0.95f, center = c1
        )
        drawCircle(
            brush = Brush.radialGradient(listOf(p.accent2.copy(alpha = glow * 0.5f), Color.Transparent), center = c2, radius = w * 0.8f),
            radius = w * 0.8f, center = c2
        )
    }
}

/** The big connect button: breathing when idle, spinning arc while connecting, ripples when connected. */
@Composable
fun ConnectOrb(status: Status, onClick: () -> Unit) {
    val p = LocalPalette.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 420f), label = "press"
    )

    val inf = rememberInfiniteTransition(label = "orb")
    val ripple by inf.animateFloat(
        0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "ripple"
    )
    val spin by inf.animateFloat(
        0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "spin"
    )
    val breathe by inf.animateFloat(
        0.97f, 1.03f,
        infiniteRepeatable(tween(2800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe"
    )

    val on = status == Status.CONNECTED
    val busy = status == Status.CONNECTING
    val core by animateColorAsState(
        when (status) {
            Status.IDLE -> p.panelAlt
            Status.CONNECTING -> p.accent.copy(alpha = 0.35f)
            Status.CONNECTED -> p.accent.copy(alpha = 0.55f)
        }, tween(500), label = "core"
    )
    val ring by animateColorAsState(
        if (on) p.accent else if (busy) p.accent2 else p.line, tween(500), label = "ring"
    )
    val iconTint by animateColorAsState(if (on) p.accent else p.sub, tween(500), label = "tint")

    Box(
        modifier = Modifier
            .size(260.dp)
            .graphicsLayer {
                val s = pressScale * (if (status == Status.IDLE) breathe else 1f)
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = interaction, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = size.minDimension / 2f
            val orbR = r * 0.62f

            if (on) {
                for (i in 0 until 3) {
                    val ph = (ripple + i / 3f) % 1f
                    drawCircle(
                        color = p.accent.copy(alpha = (1f - ph) * 0.35f),
                        radius = orbR + (r - orbR) * ph,
                        center = c,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            val glowAlpha = if (on) 0.45f else if (busy) 0.25f else 0.10f
            drawCircle(
                brush = Brush.radialGradient(listOf(p.accent.copy(alpha = glowAlpha), Color.Transparent), center = c, radius = r),
                radius = r, center = c
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(core, p.panel), center = c, radius = orbR),
                radius = orbR, center = c
            )
            drawCircle(color = ring, radius = orbR, center = c, style = Stroke(width = 3.dp.toPx()))

            if (busy) {
                val arcR = orbR + 10.dp.toPx()
                rotate(spin, pivot = c) {
                    drawArc(
                        brush = Brush.sweepGradient(listOf(Color.Transparent, p.accent2, p.accent), center = c),
                        startAngle = 0f, sweepAngle = 270f, useCenter = false,
                        topLeft = Offset(c.x - arcR, c.y - arcR),
                        size = Size(arcR * 2f, arcR * 2f),
                        style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        AnimatedContent(
            targetState = status,
            transitionSpec = {
                (fadeIn(tween(300)) + scaleIn(initialScale = 0.6f)) togetherWith fadeOut(tween(150))
            },
            label = "orbIcon"
        ) { s ->
            Icon(
                imageVector = when (s) {
                    Status.IDLE -> Icons.Default.PowerSettingsNew
                    Status.CONNECTING -> Icons.Default.Sync
                    Status.CONNECTED -> Icons.Default.Lock
                },
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .size(56.dp)
                    .graphicsLayer { rotationZ = if (s == Status.CONNECTING) spin else 0f }
            )
        }
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    corner: Dp = 20.dp,
    borderColor: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(p.panelAlt, p.panel)))
            .border(1.dp, SolidColor(borderColor ?: p.line), shape),
        content = content
    )
}

fun protocolColor(proto: String, p: Palette): Color = when {
    proto.contains("VLESS") -> p.accent
    proto.contains("Hysteria") -> Color(0xFFA78BFA)
    proto.contains("WireGuard") -> Color(0xFF60A5FA)
    else -> p.sub
}

@Composable
fun ProtocolBadge(text: String) {
    val p = LocalPalette.current
    val c = protocolColor(text, p)
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(c.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(text, color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

data class NavItem(val icon: ImageVector, val label: String)

/** Floating pill navigation; the selected item expands to show its label. */
@Composable
fun FloatingNav(selected: Int, items: List<NavItem>, onSelect: (Int) -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(32.dp))
                .background(p.panel)
                .border(1.dp, p.line, RoundedCornerShape(32.dp))
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEachIndexed { i, item ->
                val sel = i == selected
                val bg by animateColorAsState(
                    if (sel) p.accent.copy(alpha = 0.18f) else Color.Transparent, tween(300), label = "navBg"
                )
                val tint by animateColorAsState(if (sel) p.accent else p.sub, tween(300), label = "navTint")
                Row(
                    Modifier
                        .clip(RoundedCornerShape(26.dp))
                        .background(bg)
                        .animateContentSize()
                        .clickable { onSelect(i) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                    AnimatedVisibility(visible = sel) {
                        Text(
                            item.label, color = tint, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                            maxLines = 1, modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
