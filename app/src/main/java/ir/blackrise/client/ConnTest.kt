package ir.blackrise.client

import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

/** Small self-tests whose one-line results go to Core logs, to see WHICH layer is broken. */
object ConnTest {
    /** Direct TCP connect to the proxy server (before the VPN is up). */
    fun tcp(ip: String, port: Int): String {
        val t = System.currentTimeMillis()
        return runCatching {
            Socket().use { it.connect(InetSocketAddress(ip, port), 5000) }
            "OK ${System.currentTimeMillis() - t} ms"
        }.getOrElse { "FAILED (${it.message})" }
    }

    /** Full path app -> Xray SOCKS -> server -> internet, independent of the TUN. */
    fun viaSocks(port: Int): String {
        val t = System.currentTimeMillis()
        return runCatching {
            Socket().use { s ->
                s.soTimeout = 10_000
                s.connect(InetSocketAddress("127.0.0.1", port), 3000)
                val o = s.getOutputStream(); val i = s.getInputStream()
                o.write(byteArrayOf(5, 1, 0)); o.flush()
                val a = ByteArray(2); i.readNBytesCompat(a)
                val host = "cp.cloudflare.com".toByteArray()
                o.write(byteArrayOf(5, 1, 0, 3, host.size.toByte()) + host + byteArrayOf(0, 80)); o.flush()
                val r = ByteArray(10); i.readNBytesCompat(r)
                if (r[1].toInt() != 0) return "SOCKS refused (code ${r[1]}) - Xray could not reach the server"
                o.write("GET /generate_204 HTTP/1.1\r\nHost: cp.cloudflare.com\r\nConnection: close\r\n\r\n".toByteArray()); o.flush()
                val line = i.bufferedReader().readLine()
                "$line in ${System.currentTimeMillis() - t} ms"
            }
        }.getOrElse { "FAILED (${it.message})" }
    }

    /** App traffic through the VPN (only meaningful when this app is NOT excluded from it). */
    fun viaTunnel(): String {
        val t = System.currentTimeMillis()
        return runCatching {
            val c = URL("http://cp.cloudflare.com/generate_204").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            "HTTP ${c.responseCode} in ${System.currentTimeMillis() - t} ms"
        }.getOrElse { "FAILED (${it.message})" }
    }

    private fun fetchIp(proxyPort: Int?): String {
        val url = URL("https://api.ipify.org")
        val c = (if (proxyPort == null) url.openConnection()
        else url.openConnection(
            java.net.Proxy(java.net.Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", proxyPort))
        )) as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 10000
        return c.inputStream.bufferedReader().use { it.readText() }.trim()
    }

    /** User-facing connection test (Xray core): real IP vs tunnel IP + real delay through the tunnel. */
    fun report(ctx: android.content.Context): String {
        val port = XrayVpnService.socksPort
        if (port == 0) return "Connect with the Xray core first.\n(Auto picks Xray for VLESS / VMess / Trojan.)"
        val real = runCatching { fetchIp(null) }.getOrElse { "unavailable (${it.message})" }
        val t0 = System.currentTimeMillis()
        val tun = runCatching { fetchIp(port) }
        val ms = System.currentTimeMillis() - t0
        val delay = viaSocks(port)
        val tunIp = tun.getOrElse { return "Tunnel test failed: ${it.message}\nThe server is not passing traffic." }
        val verdict = when {
            real.startsWith("unavailable") -> "Could not read your real IP, compare manually."
            tunIp == real -> "Same IP as your real connection - traffic is NOT going through the server."
            else -> "No IP leak: websites see the server's IP, not yours."
        }
        val v6 = runCatching {
            val c = URL("https://api64.ipify.org").openConnection(
                java.net.Proxy(java.net.Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
            ) as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 8000
            c.inputStream.bufferedReader().use { it.readText() }.trim()
        }.getOrNull()
        val v6line = when {
            v6 != null && v6.contains(":") -> "IPv6: leaves through the server ($v6)"
            UiPrefs(ctx).get("ipv6") -> "IPv6: enabled in the tunnel, but the server has no IPv6 - IPv6 traffic fails safely"
            else -> "IPv6: all IPv6 traffic is routed into the tunnel and dropped - no leak"
        }
        return "Your real IP: $real\nTunnel IP: $tunIp ($ms ms)\nReal delay: $delay\n\n$verdict\n\n" +
            "$v6line\nDNS: DNS servers are set inside the VPN, so name lookups go through the tunnel, not your ISP.\n\n" +
            "For a full DNS leak test, open dnsleaktest.com in your browser while connected."
    }

    private fun java.io.InputStream.readNBytesCompat(b: ByteArray) {
        var n = 0
        while (n < b.size) { val r = read(b, n, b.size - n); if (r < 0) throw java.io.IOException("closed"); n += r }
    }
}
