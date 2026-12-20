package ir.blackrise.client

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** "Auto-connect on boot": reconnects the selected server when the phone starts (needs VPN permission granted once). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = ctx.applicationContext
        if (!UiPrefs(app).get("autoboot")) return
        if (VpnService.prepare(app) != null) return // permission not granted yet
        val store = ConfigStore(app)
        val prof = store.load().getOrNull(store.selected) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                CoreLog.init(app)
                CoreLog.add("boot", "auto-connect on boot")
                VpnController.userStopped = false
                VpnController.lastConfig = prof.config
                VpnController.connect(app, prof.config)
            } finally {
                pending.finish()
            }
        }
    }
}
