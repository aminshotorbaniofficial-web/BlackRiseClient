package ir.blackrise.client

import android.content.Context
import android.os.SystemClock
import java.net.InetSocketAddress
import java.net.Socket

/** TCP connect latency to a server (ms). null = not measurable (UDP protocols) or unreachable. */
object Ping {
    fun ms(ctx: Context, config: String): Int? = runCatching {
        val text = config.trim()
        if (!XrayConfig.isSupported(text)) return@runCatching null
        val host = XrayConfig.hostOf(text)
        val port = XrayConfig.portOf(text)
        val ip = ServerResolver.resolve(ctx, host) ?: return@runCatching null
        val t0 = SystemClock.elapsedRealtime()
        Socket().use { it.connect(InetSocketAddress(ip, port), 3000) }
        (SystemClock.elapsedRealtime() - t0).toInt().coerceAtLeast(1)
    }.getOrNull()
}

/** UI-only switches from the design (persisted, defaults as in the preview). */
class UiPrefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)
    companion object {
        val DEFAULTS = mapOf(
            "autoboot" to false, "autoreconnect" to true, "lock" to true, "lan" to true,
            "killswitch" to true, "fakedns" to false, "blockads" to true, "ipv6" to false,
            "mux" to true, "tfo" to false, "frag" to false, "biometric" to false,
            "clearstats" to false, "crashrep" to true, "mem" to false
        )
    }
    fun get(k: String): Boolean = p.getBoolean(k, DEFAULTS[k] ?: false)
    fun set(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
    fun reset() = p.edit().clear().apply()
}
