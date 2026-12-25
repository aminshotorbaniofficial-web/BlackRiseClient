package ir.blackrise.client

import android.content.Context
import android.os.SystemClock
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Latency to a server (ms). null = unreachable / not measurable.
 * TCP protocols (VLESS/VMess/Trojan): TCP connect time.
 * Hysteria2 (QUIC/UDP): time until the server answers a QUIC probe with Version Negotiation.
 * This is a network round-trip (RTT), NOT the full handshake, so it is a bit lower than a real connect.
 */
object Ping {
    fun ms(ctx: Context, config: String): Int? = runCatching {
        val text = config.trim()
        val low = text.lowercase()
        if (low.startsWith("hy2://") || low.startsWith("hysteria2://")) return@runCatching quic(ctx, text)
        if (!XrayConfig.isSupported(text)) return@runCatching null
        val host = XrayConfig.hostOf(text)
        val port = XrayConfig.portOf(text)
        val ip = ServerResolver.resolve(ctx, host) ?: return@runCatching null
        val t0 = SystemClock.elapsedRealtime()
        val to = UiPrefs(ctx).str("pingms", "3000").toIntOrNull() ?: 3000
        Socket().use { it.connect(InetSocketAddress(ip, port), to) }
        (SystemClock.elapsedRealtime() - t0).toInt().coerceAtLeast(1)
    }.getOrNull()

    private fun hostPort(link: String): Pair<String, Int>? {
        val m = Regex("^[a-zA-Z0-9]+://(?:[^@/?#]*@)?(\\[[^\\]]+\\]|[^:/?#,]+)(?::(\\d+))?").find(link.trim()) ?: return null
        val host = m.groupValues[1].trim('[', ']')
        val port = m.groupValues[2].toIntOrNull() ?: 443
        return host to port
    }

    private fun quic(ctx: Context, link: String): Int? {
        val (host, port) = hostPort(link) ?: return null
        val ip = ServerResolver.resolve(ctx, host) ?: return null
        // QUIC long-header packet with a reserved (greasing) version -> a compliant server must reply
        // with Version Negotiation. Client Initial-sized (>=1200 bytes) so servers don't drop it.
        val pkt = ByteArray(1200)
        val rnd = java.util.Random()
        pkt[0] = 0xC3.toByte()
        pkt[1] = 0x1a; pkt[2] = 0x2a; pkt[3] = 0x3a; pkt[4] = 0x4a
        pkt[5] = 8
        val cid = ByteArray(8).also { rnd.nextBytes(it) }
        System.arraycopy(cid, 0, pkt, 6, 8)
        pkt[14] = 8
        val scid = ByteArray(8).also { rnd.nextBytes(it) }
        System.arraycopy(scid, 0, pkt, 15, 8)
        java.net.DatagramSocket().use { sock ->
            sock.soTimeout = UiPrefs(ctx).str("pingms", "3000").toIntOrNull() ?: 3000
            val addr = InetSocketAddress(ip, port)
            sock.connect(addr)
            val t0 = SystemClock.elapsedRealtime()
            sock.send(java.net.DatagramPacket(pkt, pkt.size))
            val buf = ByteArray(1500)
            sock.receive(java.net.DatagramPacket(buf, buf.size))
            return (SystemClock.elapsedRealtime() - t0).toInt().coerceAtLeast(1)
        }
    }
}

/** UI-only switches from the design (persisted, defaults as in the preview). */
class UiPrefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)
    companion object {
        val DEFAULTS = mapOf(
            "autoboot" to false, "autoreconnect" to true, "secure" to false, "failover" to true, "lock" to false, "lan" to true,
            "killswitch" to true, "fakedns" to false, "blockads" to false, "ipv6" to false,
            "mux" to true, "tfo" to false, "frag" to false, "biometric" to false,
            "clearstats" to false, "crashrep" to true, "mem" to false
        )
    }
    fun get(k: String): Boolean = p.getBoolean(k, DEFAULTS[k] ?: false)
    fun set(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    fun str(k: String, def: String): String = p.getString(k, def) ?: def
    fun setStr(k: String, v: String) = p.edit().putString(k, v).apply()
    fun all(): Map<String, *> = p.all
    fun reset() = p.edit().clear().apply()
}
