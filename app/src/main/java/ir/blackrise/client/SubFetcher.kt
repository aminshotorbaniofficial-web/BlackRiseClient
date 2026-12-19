package ir.blackrise.client

import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL

/** Downloads a subscription URL and returns the valid server links inside it. */
object SubFetcher {
    fun fetch(url: String): List<String> {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "v2rayN/6.0 BlackRise")
        val code = c.responseCode
        if (code !in 200..299) throw Exception("HTTP $code")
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
        return text.lines().map { it.trim() }
            .filter { it.contains("://") && VpnController.validate(it) == null }
            .distinct()
    }

    fun nameOf(url: String): String =
        runCatching { java.net.URI(url).host }.getOrNull() ?: url.take(24)
}
