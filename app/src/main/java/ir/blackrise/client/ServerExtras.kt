package ir.blackrise.client

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** "12.3 GB / 100 GB · 20d left" (or the Persian equivalent); null when the panel sent no info. */
fun subUsageText(sub: Sub, fa: Boolean): String? {
    if (sub.used <= 0 && sub.total <= 0 && sub.expire <= 0) return null
    fun gb(b: Long) = String.format("%.1f GB", b / 1073741824.0)
    val traffic = if (sub.total > 0) "${gb(sub.used)} / ${gb(sub.total)}" else "${gb(sub.used)} / ∞"
    val left = if (sub.expire > 0) {
        val d = (sub.expire - System.currentTimeMillis()) / 86_400_000L
        if (d < 0) (if (fa) " · منقضی" else " · expired") else (if (fa) " · ${d} روز مانده" else " · ${d}d left")
    } else ""
    return traffic + left
}

/** Section header above each subscription's servers: name, count and usage bar. */
@Composable
fun SubHeader(title: String, count: Int, sub: Sub?) {
    val p = LocalPalette.current
    val fa = LocalLang.current == "FA"
    val usage = sub?.let { subUsageText(it, fa) }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Txt(title, p.text, 12.5f, FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Txt("$count", p.sub, 11f, FontWeight.Bold)
        }
        if (usage != null) {
            if (sub != null && sub.total > 0) {
                val f = (sub.used.toFloat() / sub.total.toFloat()).coerceIn(0f, 1f)
                Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(p.line)) {
                    Box(
                        Modifier.fillMaxWidth(f).height(5.dp).clip(RoundedCornerShape(3.dp))
                            .background(if (f > 0.9f) p.bad else p.accent)
                    )
                }
            }
            Txt(usage, p.sub, 11f, FontWeight.Medium, modifier = Modifier.padding(top = 5.dp))
        }
    }
}

/** Edit a server's display name and its config link. Returns the new Profile via onSave. */
@Composable
fun EditServerDialog(initial: Profile, onSave: (Profile) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf(initial.name) }
    var cfg by remember { mutableStateOf(initial.config) }
    var err by remember { mutableStateOf<String?>(null) }
    val fa = LocalLang.current == "FA"
    val font = LocalAppFont.current
    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = p.text, unfocusedTextColor = p.text,
        focusedBorderColor = p.accent, unfocusedBorderColor = p.line,
        focusedLabelColor = p.accent, unfocusedLabelColor = p.sub, cursorColor = p.accent
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        shape = RoundedCornerShape(24.dp),
        title = { AText("Edit server", color = p.text, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { AText("Name") },
                    textStyle = TextStyle(fontFamily = font, color = p.text, fontSize = 14.sp),
                    shape = RoundedCornerShape(14.dp), colors = colors,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = cfg, onValueChange = { cfg = it; err = null },
                    label = { AText("Config link") },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, color = p.text, fontSize = 12.sp),
                    minLines = 4, maxLines = 8,
                    shape = RoundedCornerShape(14.dp), colors = colors,
                    modifier = Modifier.fillMaxWidth()
                )
                if (err != null) Txt(err ?: "", p.bad, 11.5f, maxLines = 4, modifier = Modifier.padding(top = 8.dp))
                Txt(
                    ui("Edited servers become manual: a subscription refresh will add the original again."),
                    p.sub, 11f, maxLines = 4, modifier = Modifier.padding(top = 10.dp)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val c = cfg.trim()
                val problem = VpnController.validate(c)
                if (c.isEmpty() || problem != null) {
                    err = (if (fa) "کانفیگ نامعتبر: " else "Invalid config: ") + (problem ?: "empty")
                } else {
                    onSave(Profile(name.trim().ifEmpty { VpnController.defaultName(c) }, c, ""))
                }
            }) { AText("Save", color = p.accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { AText("Cancel", color = p.sub) } }
    )
}
