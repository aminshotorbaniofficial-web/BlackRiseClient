package ir.blackrise.client

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Checks the latest GitHub Release of the project. Runs only when the user taps "Check for updates". */
object UpdateCheck {
    const val REPO = "aminshotorbaniofficial-web/BlackRise-Client"

    data class Latest(val version: String, val url: String)

    fun latest(): Latest {
        val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        if (c.responseCode != 200) error("HTTP ${c.responseCode}")
        val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        return Latest(o.getString("tag_name").trimStart('v', 'V'), o.getString("html_url"))
    }

    private fun parts(v: String) = v.split('.', '-').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }

    fun isNewer(remote: String, local: String): Boolean {
        val a = parts(remote); val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
