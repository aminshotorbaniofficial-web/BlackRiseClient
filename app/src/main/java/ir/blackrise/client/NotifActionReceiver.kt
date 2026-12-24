package ir.blackrise.client

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Handles the Pause / Resume / Disconnect / Close buttons of the VPN notification. */
class NotifActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val app = ctx.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                when (intent.action) {
                    VpnNotif.ACT_PAUSE -> VpnController.pause(app)
                    VpnNotif.ACT_RESUME -> {
                        if (!VpnController.resume(app)) {
                            runCatching {
                                app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    }
                    VpnNotif.ACT_STOP -> VpnController.disconnect(app)
                    VpnNotif.ACT_CLOSE -> {
                        VpnController.paused = false
                        VpnNotif.clearPaused(app)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
