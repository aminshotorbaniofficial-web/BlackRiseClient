package ir.blackrise.client

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider

/** First-run guide: 3 short steps. onDone(true) = user wants to add a server right now. */
@Composable
fun WelcomeDialog(p: Palette, fa: Boolean, onDone: (addNow: Boolean) -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    val titles = if (fa) listOf("به BlackRise خوش آمدی", "۱. سرور اضافه کن", "۲. وصل شو")
    else listOf("Welcome to BlackRise", "1. Add a server", "2. Connect")
    val bodies = if (fa) listOf(
        "یک VPN سبک و سریع با هسته‌های Xray و sing-box. در سه مرحله آماده می‌شوی.",
        "لینک سرور (vless، vmess، trojan، hysteria2) یا لینک اشتراک را از کلیپ‌بورد، QR یا دستی اضافه کن.",
        "دکمهٔ بزرگ صفحهٔ اصلی را بزن. بار اول اندروید مجوز VPN می‌خواهد. بعدش از کاشی تنظیمات سریع و ویجت هم می‌توانی وصل شوی."
    ) else listOf(
        "A light, fast VPN powered by Xray and sing-box. Three quick steps and you're ready.",
        "Add a server link (vless, vmess, trojan, hysteria2) or a subscription link from the clipboard, a QR code, or by hand.",
        "Tap the big button on Home. Android asks for VPN permission the first time. You can also connect from the Quick Settings tile and the widget."
    )
    val last = step == 2
    CompositionLocalProvider(LocalLayoutDirection provides (if (fa) LayoutDirection.Rtl else LayoutDirection.Ltr)) {
    AlertDialog(
        onDismissRequest = { onDone(false) },
        containerColor = p.panel,
        shape = RoundedCornerShape(24.dp),
        title = { Txt(titles[step], p.text, 18f, FontWeight.Bold, maxLines = 2) },
        text = {
            Column {
                Txt(bodies[step], p.sub, 14f, maxLines = 8)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(3) {
                        Spacer(
                            Modifier.size(if (it == step) 18.dp else 7.dp, 7.dp).clip(CircleShape)
                                .background(if (it == step) p.accent else p.line)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (last) onDone(true) else step++ }) {
                Txt(if (last) (if (fa) "افزودن سرور" else "Add a server") else (if (fa) "بعدی" else "Next"), p.accent, 14f, FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = { onDone(false) }) { Txt(if (fa) "رد کردن" else "Skip", p.sub, 14f) }
        }
    )
    }
}
