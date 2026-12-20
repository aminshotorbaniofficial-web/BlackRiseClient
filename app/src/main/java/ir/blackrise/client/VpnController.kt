package ir.blackrise.client

import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Resolves the proxy server's own hostname BEFORE the tunnel is up.
 *
 * The phone's system/ISP DNS is often poisoned (answers like 10.10.34.x) or returns NXDOMAIN
 * for the server's domain, while v2rayNG-style clients work because they ask a public resolver.
 * So we ask public resolvers directly (DoH by IP, then plain UDP), reject private/bogus answers,
 * and only fall back to the system resolver last.
 */
object ServerResolver {
    private const val TAG = "dns"

    /**
     * Order: system resolver (what v2rayNG uses; fine for non-censored server names) -> public DoH
     * -> public UDP -> last known good answer cached on disk. Every step is logged with its error.
     */
    fun resolve(ctx: android.content.Context, host: String): String? {
        if (host.contains(':') || host.all { it.isDigit() || it == '.' }) return host
        val cache = java.io.File(ctx.filesDir, "dnscache.json")
        fun remember(ip: String) = runCatching {
            val j = if (cache.exists()) JSONObject(cache.readText()) else JSONObject()
            cache.writeText(j.put(host, ip).toString())
        }

        fun trySystem(): String? = runCatching {
            val all = InetAddress.getAllByName(host).toList()
            CoreLog.add(TAG, "system answers for $host: ${all.joinToString { it.hostAddress ?: "?" }}")
            all.filterIsInstance<Inet4Address>().firstOrNull { ok(it) }?.hostAddress
                ?: all.firstOrNull { !it.isLoopbackAddress && !it.isAnyLocalAddress }?.hostAddress // IPv6-only host
        }.onFailure { CoreLog.add(TAG, "system resolver failed: ${it.message}") }
            .getOrNull()?.also { remember(it); CoreLog.add(TAG, "$host -> $it (system)") }

        fun trySecure(): String? {
            listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/resolve").forEach { base ->
                doh(base, host)?.let { remember(it); CoreLog.add(TAG, "$host -> $it (DoH $base)"); return it }
            }
            listOf("1.1.1.1", "8.8.8.8", "9.9.9.9", "223.5.5.5").forEach { s ->
                udp(s, host)?.let { remember(it); CoreLog.add(TAG, "$host -> $it (UDP $s)"); return it }
            }
            return null
        }

        // Settings > Routing > Domain strategy: auto (system first) | secure (DoH/UDP first) | system (only)
        val mode = UiPrefs(ctx).str("domstrat", "auto")
        CoreLog.add(TAG, "domain strategy: $mode")
        val found = when (mode) {
            "secure" -> trySecure() ?: trySystem()
            "system" -> trySystem()
            else -> trySystem() ?: trySecure()
        }
        if (found != null) return found
        val cached = runCatching { JSONObject(cache.readText()).optString(host).ifBlank { null } }.getOrNull()
        CoreLog.add(TAG, "$host -> ${cached ?: "FAILED"} (${if (cached != null) "cached from an earlier success" else "all resolvers failed"})")
        return cached
    }

    private fun ok(a: InetAddress) =
        !(a.isSiteLocalAddress || a.isLoopbackAddress || a.isAnyLocalAddress || a.isLinkLocalAddress ||
            a.isMulticastAddress || (a.address[0].toInt() and 0xff) == 100 && (a.address[1].toInt() and 0xc0) == 64)

    private fun doh(base: String, host: String): String? = runCatching {
        val c = URL("$base?name=$host&type=A").openConnection() as HttpsURLConnection
        c.connectTimeout = 2500; c.readTimeout = 2500
        c.setRequestProperty("accept", "application/dns-json")
        val body = c.inputStream.bufferedReader().readText()
        val arr = JSONObject(body).optJSONArray("Answer") ?: return@runCatching null
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optInt("type") == 1) {
                val a = InetAddress.getByName(o.getString("data"))
                if (a is Inet4Address && ok(a)) return@runCatching a.hostAddress
            }
        }
        null
    }.getOrNull()

    private fun udp(server: String, host: String): String? = runCatching {
        val id = (System.nanoTime() and 0xffff).toInt()
        val q = java.io.ByteArrayOutputStream().apply {
            write(byteArrayOf((id shr 8).toByte(), id.toByte(), 1, 0, 0, 1, 0, 0, 0, 0, 0, 0))
            host.split('.').forEach { write(it.length); write(it.toByteArray()) }
            write(byteArrayOf(0, 0, 1, 0, 1))
        }.toByteArray()
        DatagramSocket().use { s ->
            s.soTimeout = 1500
            s.send(DatagramPacket(q, q.size, InetAddress.getByName(server), 53))
            val buf = ByteArray(1500)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            if (((buf[0].toInt() and 0xff) shl 8 or (buf[1].toInt() and 0xff)) != id) return@runCatching null
            var i = 12
            repeat(((buf[4].toInt() and 0xff) shl 8) or (buf[5].toInt() and 0xff)) {
                while (buf[i].toInt() != 0) i += (buf[i].toInt() and 0xff) + 1
                i += 5
            }
            repeat(((buf[6].toInt() and 0xff) shl 8) or (buf[7].toInt() and 0xff)) {
                i += if ((buf[i].toInt() and 0xc0) == 0xc0) 2 else { while (buf[i].toInt() != 0) i += (buf[i].toInt() and 0xff) + 1; 1 }
                val type = ((buf[i].toInt() and 0xff) shl 8) or (buf[i + 1].toInt() and 0xff)
                val len = ((buf[i + 8].toInt() and 0xff) shl 8) or (buf[i + 9].toInt() and 0xff)
                if (type == 1 && len == 4) {
                    val a = InetAddress.getByAddress(buf.copyOfRange(i + 10, i + 14))
                    if (ok(a)) return@runCatching a.hostAddress
                }
                i += 10 + len
            }
            null
        }
    }.getOrNull()
}
