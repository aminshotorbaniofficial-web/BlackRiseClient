package ir.blackrise.client

import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL

/** Downloads a subscription URL and returns the valid server links inside it. */
object SubFetcher {
    data class Result(val links: List<String>, val used: Long, val total: Long, val expire: Long)

    fun fetch(url: String): List<String> = fetchFull(url).links

    /** Parses "subscription-userinfo: upload=..; download=..; total=..; expire=.." (seconds). */
    private fun parseInfo(h: String?): Triple<Long, Long, Long> {
        if (h == null) return Triple(0, 0, 0)
        val m = h.split(";").mapNotNull {
            val kv = it.trim().split("=")
            if (kv.size == 2) kv[0].trim() to (kv[1].trim().toDoubleOrNull()?.toLong() ?: 0L) else null
        }.toMap()
        return Triple((m["upload"] ?: 0L) + (m["download"] ?: 0L), m["total"] ?: 0L, (m["expire"] ?: 0L) * 1000L)
    }

    fun fetchFull(url: String): Result {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "v2rayN/6.0 BlackRise")
        val code = c.responseCode
        if (code !in 200..299) throw Exception("HTTP $code")
        val info = c.getHeaderField("subscription-userinfo")
        runCatching { CoreLog.add("sub", "userinfo header = ${info ?: "(none)"}") }
        val body = c.inputStream.use { it.readBytes() }
        if (body.size > 4_000_000) throw Exception("response too large")
        var text = String(body, Charsets.UTF_8).trim()
        if (!text.contains("://")) {
            val clean = text.replace("\\s".toRegex(), "")
            val dec = runCatching { Base64.decode(clean, Base64.DEFAULT) }
                .recoverCatching { Base64.decode(clean, Base64.URL_SAFE) }
                .getOrNull() ?: throw Exception("unrecognized subscription format")
            text = String(dec, Charsets.UTF_8)
        }
        val links = text.lines().map { it.trim() }
            .filter { it.contains("://") && VpnController.validate(it) == null }
            .distinct()
        val (used, total, expire) = parseInfo(info)
        return Result(links, used, total, expire)
    }

    fun nameOf(url: String): String =
        runCatching { java.net.URI(url).host }.getOrNull() ?: url.take(24)
}
