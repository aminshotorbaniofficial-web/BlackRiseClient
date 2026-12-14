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

    private fun java.io.InputStream.readNBytesCompat(b: ByteArray) {
        var n = 0
        while (n < b.size) { val r = read(b, n, b.size - n); if (r < 0) throw java.io.IOException("closed"); n += r }
    }
}
