package ir.blackrise.client

import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Process
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Picks the right core (sing-box or WireGuard) for a profile and drives it. */
object VpnController {
    private var baseRx = 0L

    /** True once the user pressed disconnect (or never connected): no auto-reconnect then. */
    @Volatile var userStopped = true
    @Volatile var lastConfig: String? = null
    @Volatile var reconnecting = false
    @Volatile var paused = false
    private var speedJob: kotlinx.coroutines.Job? = null
    private var watching = false
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** Call once at app start: re-connects when the tunnel drops by itself (if enabled in Settings). */
    fun watch(ctx: Context) {
        if (watching) return
        watching = true
        val app = ctx.applicationContext
        ContextCompat.registerReceiver(
            app,
            object : android.content.BroadcastReceiver() {
                override fun onReceive(c: Context, i: Intent) {
                    if (UiPrefs(app).get("lock") && SingBoxVpnService.state.value == CoreState.CONNECTED) {
                        CoreLog.add("ctl", "screen off -> disconnect")
                        appScope.launch { disconnect(app) }
                    }
                }
            },
            android.content.IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        appScope.launch {
            var prev = SingBoxVpnService.state.value
            SingBoxVpnService.state.collect { s ->
                if (prev == CoreState.CONNECTED && s == CoreState.IDLE && !userStopped && !reconnecting) {
                    reconnectLoop(app)
                }
                prev = s
                runCatching { ConnectWidget.refresh(app) }
                speedJob?.cancel()
                if (s == CoreState.CONNECTED) speedJob = appScope.launch { speedLoop(app) }
            }
        }
    }

    /** Servers to try, starting with [first] and then the rest of the list in order. */
    private fun rotation(app: Context, first: String): List<String> {
        val all = ConfigStore(app).load().map { it.config }.distinct()
        val i = all.indexOf(first)
        return if (i < 0) listOf(first) + all else all.drop(i) + all.take(i)
    }

    /** Updates the notification with live speed every 2 s (only while the screen is on). */
    private suspend fun speedLoop(app: Context) {
        val pm = app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        var last = stats()
        var t = android.os.SystemClock.elapsedRealtime()
        while (SingBoxVpnService.state.value == CoreState.CONNECTED) {
            delay(2000)
            if (!pm.isInteractive) continue
            val cur = stats() ?: continue
            val now = android.os.SystemClock.elapsedRealtime()
            val l = last
            val dt = (now - t).coerceAtLeast(1) / 1000.0
            if (l != null && SingBoxVpnService.state.value == CoreState.CONNECTED) {
                VpnNotif.update(
                    app,
                    ((cur.first - l.first).coerceAtLeast(0) / dt).toLong(),
                    ((cur.second - l.second).coerceAtLeast(0) / dt).toLong()
                )
            }
            last = cur; t = now
        }
    }

    /** Disconnects but keeps a "Paused" notification so one tap resumes the same server. */
    suspend fun pause(ctx: Context) {
        if (lastConfig == null) return
        disconnect(ctx)
        paused = true
        VpnNotif.showPaused(ctx)
    }

    /** Returns false if the UI is needed (VPN permission missing). */
    suspend fun resume(ctx: Context): Boolean {
        val cfg = lastConfig ?: return false
        if (UiPrefs(ctx).get("biometric")) return false
        if (android.net.VpnService.prepare(ctx) != null) return false
        VpnNotif.clearPaused(ctx)
        paused = false
        userStopped = false
        if (connect(ctx, cfg).isFailure) { paused = true; VpnNotif.showPaused(ctx) }
        return true
    }

    private fun reconnectLoop(app: Context) {
        val ui = UiPrefs(app)
        if (!ui.get("autoreconnect")) return
        val first = lastConfig ?: return
        val ring = rotation(app, first)
        val failover = ui.get("failover") && ring.size > 1
        reconnecting = true
        appScope.launch {
            try {
                for (i in 1..20) {
                    delay(minOf(3000L * i, 30000L))
                    if (userStopped) return@launch
                    // Each server gets 2 tries, then we move on to the next one (if failover is on).
                    val cfg = if (failover) ring[((i - 1) / 2) % ring.size] else first
                    if (cfg != first && cfg != lastConfig) CoreLog.add("ctl", "failover -> next server")
                    CoreLog.add("ctl", "auto-reconnect attempt $i")
                    if (connect(app, cfg).isSuccess) {
                        CoreLog.add("ctl", "auto-reconnect ok")
                        if (cfg != first) {
                            lastConfig = cfg
                            val store = ConfigStore(app)
                            val idx = store.load().indexOfFirst { it.config == cfg }
                            if (idx >= 0) store.selected = idx
                        }
                        return@launch
                    }
                }
            } finally {
                reconnecting = false
            }
        }
    }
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

    enum class Engine { XRAY, SINGBOX }

    /**
     * Which engine runs this link, and why. Setting "core": auto | xray | singbox.
     * Auto = Xray for everything Xray can dial (it supports every transport 3x-ui produces and uses the
     * lighter tun2socks path); sing-box only for Hysteria2 and raw sing-box JSON.
     */
    fun chooseEngine(ctx: Context, text: String): Pair<Engine, String> {
        val xrayOk = XrayConfig.isSupported(text)
        val sbOk = SingBoxConfig.isLink(text)
        val pref = ConfigStore(ctx).core
        return when {
            !xrayOk -> Engine.SINGBOX to "only sing-box can dial this protocol"
            !sbOk -> Engine.XRAY to "only Xray can dial this protocol"
            pref == "singbox" -> Engine.SINGBOX to "chosen in Settings"
            pref == "xray" -> Engine.XRAY to "chosen in Settings"
            else -> {
                val sbCan = runCatching { SingBoxConfig.fromLink(text) }.isSuccess
                if (!sbCan) Engine.XRAY to "auto: transport not supported by sing-box (xhttp/kcp/...)"
                else Engine.XRAY to "auto: lightest path for VLESS/VMess/Trojan"
            }
        }
    }

    fun isUp(): Boolean =
        VpnManager.isUp() || SingBoxVpnService.state.value == CoreState.CONNECTED

    suspend fun connect(ctx: Context, text: String): Result<Unit> =
        if (isSingBox(text)) connectSingBox(ctx, text) else VpnManager.connect(text)

    suspend fun disconnect(ctx: Context) {
        userStopped = true
        paused = false
        VpnNotif.clearPaused(ctx)
        run {
            listOf(
                Intent(ctx, SingBoxVpnService::class.java).setAction(SingBoxVpnService.ACTION_STOP),
                Intent(ctx, XrayVpnService::class.java).setAction(XrayVpnService.ACTION_STOP)
            ).forEach { runCatching { ctx.startService(it) } }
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
        val (engine, why) = chooseEngine(ctx, text)
        CoreLog.add("ctl", "engine=$engine ($why)")

        // Heavy / blocking prep off the main thread (DNS lookup must happen BEFORE the VPN is up).
        val prep = withContext(Dispatchers.IO) {
            val host = if (XrayConfig.isSupported(text)) runCatching { XrayConfig.hostOf(text) }.getOrNull()
            else SingBoxConfig.hostOfLink(text)
            val ip = host?.let { ServerResolver.resolve(ctx, it) }
            if (ip != null && XrayConfig.isSupported(text)) {
                val port = XrayConfig.portOf(text)
                CoreLog.add("test", "server $ip:$port direct TCP: " + ConnTest.tcp(ip, port))
            }
            if (engine == Engine.XRAY) {
                if (!XrayRunner.isAvailable(ctx)) throw Exception("Xray core is not included in this build")
                if (!TProxyService.load()) throw Exception("tun2socks library is not included in this build")
                val port = XrayRunner.freePort()
                val sip = ip ?: throw Exception("Could not resolve server address ${host} (DNS blocked?). Check internet or use the server IP.")
                val ui = UiPrefs(ctx)
                val tune = XrayConfig.Tune(mux = ui.get("mux"), tfo = ui.get("tfo"), frag = ui.get("frag"), fakedns = ui.get("fakedns"))
                CoreLog.add("ctl", "tuning: mux=${tune.mux} tfo=${tune.tfo} fragment=${tune.frag} fakedns=${tune.fakedns}")
                Triple(XrayConfig.fromLink(text, port, sip, tune), port, null as String?)
            } else {
                Triple(null as String?, 0, SingBoxConfig.fromLink(text, ip))
            }
        }
        val (xrayJson, xrayPort, sbCfg) = prep

        withContext(Dispatchers.Main) {
            val uid = Process.myUid()
            baseRx = TrafficStats.getUidRxBytes(uid).coerceAtLeast(0)
            baseTx = TrafficStats.getUidTxBytes(uid).coerceAtLeast(0)

            SingBoxVpnService.lastError = null
            SingBoxVpnService.state.value = CoreState.CONNECTING
            val intent = if (engine == Engine.XRAY) {
                Intent(ctx, XrayVpnService::class.java).setAction(XrayVpnService.ACTION_START)
                    .putExtra(XrayVpnService.EXTRA_XRAY_JSON, xrayJson)
                    .putExtra(XrayVpnService.EXTRA_XRAY_PORT, xrayPort)
            } else {
                Intent(ctx, SingBoxVpnService::class.java).setAction(SingBoxVpnService.ACTION_START)
                    .putExtra(SingBoxVpnService.EXTRA_CONFIG, sbCfg)
            }
            ContextCompat.startForegroundService(ctx, intent)

            val result = withTimeoutOrNull(30_000) {
                SingBoxVpnService.state.first { it != CoreState.CONNECTING }
            }
            if (result != CoreState.CONNECTED) {
                // While auto-reconnecting keep the kill-switch tunnel up instead of tearing it down.
                if (!reconnecting) listOf(
                    Intent(ctx, SingBoxVpnService::class.java).setAction(SingBoxVpnService.ACTION_STOP),
                    Intent(ctx, XrayVpnService::class.java).setAction(XrayVpnService.ACTION_STOP)
                ).forEach { runCatching { ctx.startService(it) } }
                throw Exception(SingBoxVpnService.lastError ?: "connection timed out")
            }
        }
    }
}
