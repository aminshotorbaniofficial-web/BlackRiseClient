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
    }

    private var pfd: ParcelFileDescriptor? = null
    @Volatile private var running = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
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

        SingBoxVpnService.state.value = CoreState.CONNECTING
        SingBoxVpnService.lastError = null
        Thread {
            try {
                CoreLog.init(applicationContext)
                CoreLog.add("svc", "starting, engine=xray + tun2socks")
                XrayRunner.onDied = {
                    CoreLog.add("svc", "Xray died unexpectedly, stopping VPN")
                    SingBoxVpnService.lastError = "Xray stopped unexpectedly"
                    Thread { shutdown() }.start()
                }
                XrayRunner.start(applicationContext, json, port)

                if (!TProxyService.load()) throw Exception("tun2socks library (libhev-socks5-tunnel.so) is missing in this build")
                val b = Builder().setSession("BlackRise").setMtu(1500)
                if (Build.VERSION.SDK_INT >= 29) b.setMetered(false)
                b.addAddress(TUN_ADDR, 30)
                AppRouting.addRoutes(b, applicationContext)
                b.addDnsServer("1.1.1.1")
                b.addDnsServer("8.8.8.8")
                AppRouting.addApps(b, applicationContext)
                val p = b.establish() ?: throw Exception("VPN permission missing or revoked")
                pfd = p

                val cfg = File(filesDir, "hev-socks5-tunnel.yaml")
                cfg.writeText(
                    """
                    tunnel:
                      mtu: 1500
                      ipv4: $TUN_ADDR
                    socks5:
                      port: $port
                      address: 127.0.0.1
                      udp: 'udp'
                    misc:
                      tcp-read-write-timeout: 300000
                      udp-read-write-timeout: 60000
                      log-level: warn
                    """.trimIndent()
                )
                if (!TProxyService.start(cfg.absolutePath, p.fd)) throw Exception("tun2socks failed to start")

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
                shutdown()
            }
        }.start()
        return START_NOT_STICKY
    }

    @Synchronized
    private fun shutdown() {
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
