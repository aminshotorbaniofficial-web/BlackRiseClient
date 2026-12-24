package ir.blackrise.client

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat

/** Notification shown while the VPN is up (Pause / Disconnect) or paused (Resume / Close). */
object VpnNotif {
    const val CHANNEL_ID = "vpn"
    const val ID = 1
    const val ID_PAUSED = 2

    const val ACT_PAUSE = "ir.blackrise.client.N_PAUSE"
    const val ACT_RESUME = "ir.blackrise.client.N_RESUME"
    const val ACT_STOP = "ir.blackrise.client.N_STOP"
    const val ACT_CLOSE = "ir.blackrise.client.N_CLOSE"

    enum class Mode { CONNECTED, PAUSED }

    private fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            ctx.getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL_ID, "VPN", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun act(ctx: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, code, Intent(ctx, NotifActionReceiver::class.java).setAction(action).setPackage(ctx.packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun mix(a: Color, b: Color, t: Float) = Color(
        a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f
    )

    fun speed(b: Long): String = when {
        b >= 1_048_576 -> String.format("%.1f MB/s", b / 1_048_576.0)
        b >= 1024 -> String.format("%.0f KB/s", b / 1024.0)
        else -> "$b B/s"
    }

    private fun currentName(ctx: Context): Pair<String, String?> {
        val cfg = VpnController.lastConfig
        val prof = ConfigStore(ctx).load().firstOrNull { it.config == cfg } ?: QuickConnect.selectedProfile(ctx)
        val proto = (cfg ?: prof?.config)?.let { runCatching { VpnController.protocolName(it) }.getOrNull() }
        return (prof?.name ?: "BlackRise") to proto
    }

    fun build(ctx: Context, mode: Mode, rx: Long = 0, tx: Long = 0): Notification {
        ensureChannel(ctx)
        val store = ConfigStore(ctx)
        val p = Palettes[store.theme.coerceIn(0, Palettes.size - 1)]
        val fa = store.language == "FA"
        val on = mode == Mode.CONNECTED
        val (name, proto) = currentName(ctx)

        val rv = RemoteViews(ctx.packageName, R.layout.notif_vpn)
        rv.setInt(R.id.n_ring, "setColorFilter", (if (on) p.accent else p.line).toArgb())
        rv.setInt(R.id.n_orb, "setColorFilter", (if (on) p.accent else mix(p.panelAlt, p.sub, 0.35f)).toArgb())
        rv.setInt(R.id.n_icon, "setColorFilter", (if (on) p.accentText else p.text).toArgb())
        rv.setTextViewText(R.id.n_title, (if (on) (if (fa) "متصل" else "Connected") else (if (fa) "متوقف شد" else "Paused")) + " · " + name)
        rv.setTextViewText(
            R.id.n_sub,
            if (on) {
                if (rx == 0L && tx == 0L) (proto ?: "") else "↓ ${speed(rx)}   ↑ ${speed(tx)}"
            } else (if (fa) "برای ادامه، پخش را بزن" else "Tap play to resume")
        )

        val btnBg = mix(p.panelAlt, p.sub, 0.25f).toArgb()
        // Button 1: Pause (or Resume). Button 2: Disconnect (or Close).
        rv.setInt(R.id.n_b1_bg, "setColorFilter", (if (on) btnBg else p.accent.toArgb()))
        rv.setImageViewResource(R.id.n_b1_icon, if (on) R.drawable.ic_n_pause else R.drawable.ic_n_play)
        rv.setInt(R.id.n_b1_icon, "setColorFilter", (if (on) p.text else p.accentText).toArgb())
        rv.setOnClickPendingIntent(R.id.n_b1, act(ctx, if (on) ACT_PAUSE else ACT_RESUME, 10))

        rv.setInt(R.id.n_b2_bg, "setColorFilter", btnBg)
        rv.setImageViewResource(R.id.n_b2_icon, if (on) R.drawable.ic_widget_power else R.drawable.ic_n_close)
        rv.setInt(R.id.n_b2_icon, "setColorFilter", p.bad.toArgb())
        rv.setOnClickPendingIntent(R.id.n_b2, act(ctx, if (on) ACT_STOP else ACT_CLOSE, 11))

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("BlackRise")
            .setContentText(if (on) "VPN active" else "VPN paused")
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(rv)
            .setCustomBigContentView(rv)
            .setColor(p.accent.toArgb())
            .setContentIntent(open)
            .setOnlyAlertOnce(true)
            .setOngoing(on)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
        return b.build()
    }

    fun update(ctx: Context, rx: Long, tx: Long) {
        runCatching {
            ctx.getSystemService(NotificationManager::class.java).notify(ID, build(ctx, Mode.CONNECTED, rx, tx))
        }
    }

    fun showPaused(ctx: Context) {
        runCatching {
            ctx.getSystemService(NotificationManager::class.java).notify(ID_PAUSED, build(ctx, Mode.PAUSED))
        }
    }

    fun clearPaused(ctx: Context) {
        runCatching { ctx.getSystemService(NotificationManager::class.java).cancel(ID_PAUSED) }
    }
}
