package ir.blackrise.client

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Home-screen widget styled with the app's current palette. Tap the orb to connect / disconnect. */
class ConnectWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val rv = build(ctx)
        ids.forEach { mgr.updateAppWidget(it, rv) }
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_TOGGLE) {
            if (!QuickConnect.toggle(ctx)) {
                runCatching {
                    ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            runCatching { refresh(ctx) }
        }
    }

    companion object {
        const val ACTION_TOGGLE = "ir.blackrise.client.WIDGET_TOGGLE"

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, ConnectWidget::class.java))
            if (ids.isEmpty()) return
            val rv = build(ctx)
            ids.forEach { mgr.updateAppWidget(it, rv) }
        }

        private fun mix(a: Color, b: Color, t: Float) = Color(
            a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t,
            a.blue + (b.blue - a.blue) * t, 1f
        )

        fun build(ctx: Context): RemoteViews {
            val store = ConfigStore(ctx)
            val p = Palettes[store.theme.coerceIn(0, Palettes.size - 1)]
            val fa = store.language == "FA"
            val state = SingBoxVpnService.state.value
            val on = state == CoreState.CONNECTED
            val busy = state == CoreState.CONNECTING

            val rv = RemoteViews(ctx.packageName, R.layout.widget_connect)
            rv.setInt(R.id.w_bg, "setColorFilter", p.panel.toArgb())
            rv.setInt(R.id.w_stroke, "setColorFilter", p.line.toArgb())
            rv.setInt(R.id.w_ring, "setColorFilter", (if (on || busy) p.accent else p.line).toArgb())
            rv.setInt(R.id.w_orb, "setColorFilter", (if (on) p.accent else if (busy) mix(p.panelAlt, p.accent, 0.4f) else p.panelAlt).toArgb())
            rv.setInt(R.id.w_icon, "setColorFilter", (if (on) p.accentText else if (busy) p.accent else p.sub).toArgb())
            rv.setTextColor(R.id.w_title, p.sub.toArgb())
            rv.setTextColor(R.id.w_status, (if (on) p.accent else p.text).toArgb())
            rv.setTextColor(R.id.w_server, p.sub.toArgb())
            rv.setTextViewText(
                R.id.w_status,
                when {
                    on -> if (fa) "متصل" else "Connected"
                    busy -> if (fa) "در حال اتصال…" else "Connecting…"
                    else -> if (fa) "قطع" else "Disconnected"
                }
            )
            rv.setTextViewText(
                R.id.w_server,
                QuickConnect.selectedProfile(ctx)?.name ?: (if (fa) "سروری انتخاب نشده" else "No server selected")
            )

            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val toggle = PendingIntent.getBroadcast(
                ctx, 1, Intent(ctx, ConnectWidget::class.java).setAction(ACTION_TOGGLE), flags
            )
            val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), flags)
            rv.setOnClickPendingIntent(R.id.w_orbBox, toggle)
            rv.setOnClickPendingIntent(R.id.w_root, open)
            return rv
        }
    }
}
