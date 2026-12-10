package ir.blackrise.client

import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Process
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Picks the right core (sing-box or WireGuard) for a profile and drives it. */
object VpnController {
    private var baseRx = 0L
    private var baseTx = 0L

    /** Anything handled by the sing-box service (directly, or through Xray). */
    private fun isSingBox(text: String) = SingBoxConfig.isLink(text) || XrayConfig.isSupported(text)

    fun protocolName(text: String): String =
        if (!SingBoxConfig.isLink(text) && XrayConfig.isSupported(text)) XrayConfig.protocolOf(text) ?: "Xray"
        else SingBoxConfig.protocolOf(text)

    fun defaultName(text: String): String =
        (if (XrayConfig.isSupported(text)) XrayConfig.nameOf(text)
        else if (isSingBox(text)) SingBoxConfig.nameOf(text) else null) ?: protocolName(text)

    /** null = valid. A link is valid if at least one core can dial it. */
    fun validate(text: String): String? =
        if (isSingBox(text)) {
            val sb = if (SingBoxConfig.isLink(text))
                runCatching { SingBoxConfig.fromLink(text) }.exceptionOrNull() else Exception("n/a")
            val xr = if (XrayConfig.isSupported(text))
                runCatching { XrayConfig.fromLink(text, 1080, null) }.exceptionOrNull() else Exception("n/a")
            if (sb == null || xr == null) null
            else (xr.takeIf { XrayConfig.isSupported(text) } ?: sb).let { it.message ?: it.toString() }
        } else {
            VpnManager.validate(text)
        }

    /** Xray is used when chosen in Settings, or when only Xray can dial the link (vmess/trojan/xhttp/kcp). */
    private fun wantsXray(ctx: Context, text: String): Boolean {
        if (!XrayConfig.isSupported(text)) return false
        if (!SingBoxConfig.isLink(text)) return true
        if (ConfigStore(ctx).core == "xray") return true
        return runCatching { SingBoxConfig.fromLink(text); false }.getOrDefault(true)
    }

    fun isUp(): Boolean =
        VpnManager.isUp() || SingBoxVpnService.state.value == CoreState.CONNECTED

    suspend fun connect(ctx: Context, text: String): Result<Unit> =
        if (isSingBox(text)) connectSingBox(ctx, text) else VpnManager.connect(text)

    suspend fun disconnect(ctx: Context) {
        if (SingBoxVpnService.state.value != CoreState.IDLE) {
            ctx.startService(
                Intent(ctx, SingBoxVpnService::class.java).setAction(SingBoxVpnService.ACTION_STOP)
            )
            withTimeoutOrNull(8_000) {
                SingBoxVpnService.state.first { it == CoreState.IDLE }
            }
        }
        if (VpnManager.isUp()) VpnManager.disconnect()
    }

    suspend fun stats(): Pair<Long, Long>? =
        if (SingBoxVpnService.state.value == CoreState.CONNECTED) {
            withContext(Dispatchers.IO) {
                val uid = Process.myUid()
                val rx = TrafficStats.getUidRxBytes(uid)
                val tx = TrafficStats.getUidTxBytes(uid)
                if (rx < 0 || tx < 0) null
                else Pair((rx - baseRx).coerceAtLeast(0), (tx - baseTx).coerceAtLeast(0))
            }
        } else {
            VpnManager.stats()
        }

    private suspend fun connectSingBox(ctx: Context, text: String): Result<Unit> = runCatching {
        CoreLog.init(ctx)
        // Heavy / blocking prep off the main thread (DNS lookup must happen BEFORE the VPN is up).
        val (cfg, xrayJson, xrayPort) = withContext(Dispatchers.IO) {
            if (wantsXray(ctx, text)) {
                if (!XrayRunner.isAvailable(ctx)) throw Exception("Xray core is not included in this build")
                val port = XrayRunner.freePort()
                val host = XrayConfig.hostOf(text)
                val ip = resolveV4(host)
                CoreLog.add("ctl", "xray mode: $host -> ${ip ?: "(unresolved, using name)"}")
                Triple(SingBoxConfig.viaSocks(port), XrayConfig.fromLink(text, port, ip), port)
            } else {
                Triple(SingBoxConfig.fromLink(text), null, 0)
            }
        }
        withContext(Dispatchers.Main) {
            val uid = Process.myUid()
            baseRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0)
            baseTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0)

            SingBoxVpnService.lastError = null
            SingBoxVpnService.state.value = CoreState.CONNECTING
            val intent = Intent(ctx, SingBoxVpnService::class.java)
                .setAction(SingBoxVpnService.ACTION_START)
                .putExtra(SingBoxVpnService.EXTRA_CONFIG, cfg)
            if (xrayJson != null) {
                intent.putExtra(SingBoxVpnService.EXTRA_XRAY_JSON, xrayJson)
                    .putExtra(SingBoxVpnService.EXTRA_XRAY_PORT, xrayPort)
            }
            ContextCompat.startForegroundService(ctx, intent)

            val result = withTimeoutOrNull(30_000) {
                SingBoxVpnService.state.first { it != CoreState.CONNECTING }
            }
            if (result != CoreState.CONNECTED) {
                ctx.startService(
                    Intent(ctx, SingBoxVpnService::class.java).setAction(SingBoxVpnService.ACTION_STOP)
                )
                throw Exception(SingBoxVpnService.lastError ?: "connection timed out")
            }
        }
    }

    /** First IPv4 for [host] (or the literal itself); null if it can't be resolved. */
    private fun resolveV4(host: String): String? {
        if (host.all { it.isDigit() || it == '.' } || host.contains(':')) return host
        return runCatching {
            java.net.InetAddress.getAllByName(host).firstOrNull { it is java.net.Inet4Address }?.hostAddress
        }.getOrNull()
    }
}
