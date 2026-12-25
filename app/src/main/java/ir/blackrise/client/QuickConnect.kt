package ir.blackrise.client

import android.content.Context
import android.net.VpnService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** One-tap connect/disconnect shared by the Quick Settings tile and the home-screen widget. */
object QuickConnect {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun selectedProfile(ctx: Context): Profile? {
        val store = ConfigStore(ctx)
        return store.load().getOrNull(store.selected)
    }

    /** Returns false when the app UI is needed (no server added, or VPN permission not granted yet). */
    fun toggle(ctx: Context): Boolean {
        val app = ctx.applicationContext
        when (SingBoxVpnService.state.value) {
            CoreState.CONNECTING -> return true
            CoreState.CONNECTED -> {
                scope.launch { VpnController.disconnect(app) }
                return true
            }
            else -> {}
        }
        if (UiPrefs(app).get("biometric")) return false // app lock on: connect only from inside the app
        val prof = selectedProfile(app) ?: return false
        if (VpnService.prepare(app) != null) return false
        scope.launch {
            CoreLog.init(app)
            VpnController.userStopped = false
            VpnController.lastConfig = prof.config
            VpnController.connect(app, prof.config)
        }
        return true
    }
}
