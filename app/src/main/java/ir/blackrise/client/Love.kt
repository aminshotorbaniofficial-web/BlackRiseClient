package ir.blackrise.client

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Quiet signature line for the About dialog: "Made with M ♥" with a slow heartbeat.
 * Tap the heart to toggle a small hidden note.
 */
@Composable
fun MadeWithLove(p: Palette, fa: Boolean) {
    var taps by remember { mutableIntStateOf(0) }
    val beat by rememberInfiniteTransition(label = "beat").animateFloat(
        initialValue = 1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2200
                1f at 0
                1.28f at 150
                1f at 300
                1.18f at 450
                1f at 650
                1f at 2200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "beat"
    )
    val secret = taps % 2 == 1
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Crossfade(targetState = secret, label = "love", modifier = Modifier.weight(1f, fill = false)) { sec ->
            if (!sec) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt("Made with ", p.sub.a(0.7f), 12f)
                    Txt("M", p.accent, 12f, FontWeight.Bold)
                }
            } else {
                Txt(
                    if (fa) "برای M، که بهم انگیزه داد" else "For M, who gave me the drive",
                    p.accent, 12f, FontWeight.Medium
                )
            }
        }
        Txt(
            "♥", p.accent, 15f, FontWeight.Bold,
            modifier = Modifier
                .padding(start = 6.dp)
                .graphicsLayer { scaleX = beat; scaleY = beat }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { taps++ }
        )
    }
}
