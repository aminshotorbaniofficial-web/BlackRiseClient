package ir.blackrise.client

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import java.io.File

/**
 * Independent Xray mode, same architecture as v2rayNG:
 *   apps -> TUN (this VpnService) -> hev-socks5-tunnel (tun2socks, in-process, C) -> SOCKS5 -> Xray (child process) -> server
 * sing-box/libbox is NOT involved. This app is excluded from the VPN so Xray's own sockets
 * reach the real network without needing protect().
 * State is shared with SingBoxVpnService so the UI/controller stay the same.
 */
class XrayVpnService : VpnService() {

    companion object {
        const val ACTION_START = "ir.blackrise.client.XRAY_START"
        const val ACTION_STOP = "ir.blackrise.client.XRAY_STOP"
        const val EXTRA_XRAY_JSON = "xray_json"
        const val EXTRA_XRAY_PORT = "xray_port"
        private const val CHANNEL_ID = "vpn"
        private const val NOTIF_ID = 1
        private const val TUN_ADDR = "10.10.14.1"
        private const val TUN_ADDR6 = "fdfe:dcba:9876::1"
        /** Local SOCKS port of the running Xray (0 = not running); used by the in-app connection test. */
        @Volatile var socksPort = 0
    }

    private var pfd: ParcelFileDescriptor? = null
    @Volatile private var running = false
    @Volatile private var everUp = false
    @Volatile private var held = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            VpnController.userStopped = true
            Thread { shutdown() }.start()
            return START_NOT_STICKY
        }
        startForegroundCompat()

        val json = intent?.getStringExtra(EXTRA_XRAY_JSON)
        val port = intent?.getIntExtra(EXTRA_XRAY_PORT, 0) ?: 0
        if (json == null || port == 0) {
            Thread { shutdown() }.start()
            return START_NOT_STICKY
        }
        if (running) return START_NOT_STICKY
        running = true
        socksPort = port

        SingBoxVpnService.state.value = CoreState.CONNECTING
        SingBoxVpnService.lastError = null
        Thread {
            try {
                CoreLog.init(applicationContext)
                CoreLog.add("svc", "starting, engine=xray + tun2socks")
                XrayRunner.onDied = {
                    CoreLog.add("svc", "Xray died unexpectedly, stopping VPN")
                    SingBoxVpnService.lastError = "Xray stopped unexpectedly"
                    Thread { holdOrShutdown() }.start()
                }
                XrayRunner.start(applicationContext, json, port)

                if (!TProxyService.load()) throw Exception("tun2socks library (libhev-socks5-tunnel.so) is missing in this build")
                val mtu = AppRouting.mtu(applicationContext)
                val dns = AppRouting.dnsServers(applicationContext)
                CoreLog.add("svc", "mtu=$mtu dns=$dns")
                val b = Builder().setSession("BlackRise").setMtu(mtu)
                if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
                b.addAddress(TUN_ADDR, 30)
                // IPv6: always route ::/0 into the tunnel so v6 can never leak around it.
                // Off = tun2socks drops it (apps fall back to IPv4); On = it is forwarded.
                val v6 = UiPrefs(applicationContext).get("ipv6")
                b.addAddress(TUN_ADDR6, 126)
                b.addRoute("::", 0)
                AppRouting.addRoutes(b, applicationContext)
                dns.forEach { b.addDnsServer(it) }
                if (v6) { b.addDnsServer("2606:4700:4700::1111"); b.addDnsServer("2001:4860:4860::8888") }
                AppRouting.addApps(b, applicationContext)
                val p = b.establish() ?: throw Exception("VPN permission missing or revoked")
                val old = pfd
                pfd = p
                runCatching { old?.close() }

                val cfg = File(filesDir, "hev-socks5-tunnel.yaml")
                cfg.writeText(
                    buildList {
                        add("tunnel:")
                        add("  mtu: $mtu")
                        add("  ipv4: $TUN_ADDR")
                        if (v6) add("  ipv6: '$TUN_ADDR6'")
                        add("socks5:")
                        add("  port: $port")
                        add("  address: 127.0.0.1")
                        add("  udp: 'udp'")
                        add("misc:")
                        add("  tcp-read-write-timeout: 300000")
                        add("  udp-read-write-timeout: 60000")
                        add("  log-level: warn")
                    }.joinToString("\n") + "\n"
                )
                if (!TProxyService.start(cfg.absolutePath, p.fd)) throw Exception("tun2socks failed to start")

                everUp = true
                held = false
                SingBoxVpnService.state.value = CoreState.CONNECTED
                CoreLog.add("svc", "connected")
                Thread {
                    runCatching {
                        CoreLog.add("test", "xray SOCKS path -> internet: " + ConnTest.viaSocks(port))
                    }
                }.start()
            } catch (e: Throwable) {
                CoreLog.add("svc", "start failed: ${e.message ?: e}")
                SingBoxVpnService.lastError = e.message ?: e.toString()
                holdOrShutdown()
            }
        }.start()
        return START_NOT_STICKY
    }

    /** Kill switch: if the core dies after the tunnel was up, keep the TUN open (nobody reads it = traffic blocked). */
    private fun holdOrShutdown() {
        val ks = UiPrefs(applicationContext).get("killswitch")
        if (ks && !VpnController.userStopped && (everUp || held) && pfd != null) hold() else shutdown()
    }

    @Synchronized
    private fun hold() {
        XrayRunner.onDied = null
        runCatching { TProxyService.stop() }
        XrayRunner.stop()
        running = false
        held = true
        SingBoxVpnService.lastError = "Connection lost - traffic blocked by kill switch"
        CoreLog.add("svc", "kill switch: tunnel kept up, traffic blocked until reconnect")
        SingBoxVpnService.state.value = CoreState.IDLE
    }

    @Synchronized
    private fun shutdown() {
        held = false
        everUp = false
        socksPort = 0
        XrayRunner.onDied = null
        runCatching { TProxyService.stop() }
        runCatching { pfd?.close() }
        pfd = null
        XrayRunner.stop()
        running = false
        SingBoxVpnService.state.value = CoreState.IDLE
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    override fun onRevoke() {
        Thread { shutdown() }.start()
    }

    override fun onDestroy() {
        XrayRunner.onDied = null
        runCatching { TProxyService.stop() }
        runCatching { pfd?.close() }
        pfd = null
        XrayRunner.stop()
        running = false
        SingBoxVpnService.state.value = CoreState.IDLE
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "VPN", NotificationManager.IMPORTANCE_LOW))
        }
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("BlackRise")
            .setContentText("VPN active (Xray)")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(pi)
            .setOngoing(true)
            .addAction(
                0, "Disconnect",
                PendingIntent.getService(
                    this, 1, Intent(this, XrayVpnService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTIF_ID, n)
        } catch (e: Throwable) {
            SingBoxVpnService.lastError = e.message ?: e.toString()
            Thread { shutdown() }.start()
        }
    }
}
