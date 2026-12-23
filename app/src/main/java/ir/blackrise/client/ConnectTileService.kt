package ir.blackrise.client

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Quick Settings tile: tap to connect / disconnect the selected server. */
class ConnectTileService : TileService() {
    private var job: Job? = null

    override fun onStartListening() {
        job?.cancel()
        job = CoroutineScope(Dispatchers.Main).launch {
            SingBoxVpnService.state.collect { render(it) }
        }
    }

    override fun onStopListening() {
        job?.cancel()
        job = null
    }

    override fun onClick() {
        if (!QuickConnect.toggle(this)) openApp()
    }

    private fun render(s: CoreState) {
        val tile = qsTile ?: return
        val fa = ConfigStore(this).language == "FA"
        val name = QuickConnect.selectedProfile(this)?.name
        tile.label = name ?: "BlackRise"
        tile.state = when (s) {
            CoreState.CONNECTED -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = when (s) {
                CoreState.CONNECTED -> if (fa) "متصل" else "Connected"
                CoreState.CONNECTING -> if (fa) "در حال اتصال…" else "Connecting…"
                else -> if (fa) "قطع" else "Disconnected"
            }
        }
        tile.updateTile()
    }

    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
