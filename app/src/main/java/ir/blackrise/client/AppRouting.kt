package ir.blackrise.client

import android.content.Context
import android.net.VpnService

/** Per-app proxy mode + LAN bypass, applied to the VpnService.Builder of both engines. */
class AppRouting(ctx: Context) {
    private val p = ctx.getSharedPreferences("routing", Context.MODE_PRIVATE)

    /** "all" | "include" (only selected apps use the tunnel) | "exclude" (selected apps bypass it) */
    var mode: String
        get() = p.getString("mode", "all") ?: "all"
        set(v) { p.edit().putString("mode", v).apply() }

    var packages: Set<String>
        get() = p.getStringSet("pkgs", emptySet()) ?: emptySet()
        set(v) { p.edit().putStringSet("pkgs", v.toSet()).apply() }

    companion object {
        val DNS = linkedMapOf(
            "cloudflare" to listOf("1.1.1.1", "1.0.0.1"),
            "google" to listOf("8.8.8.8", "8.8.4.4"),
            "quad9" to listOf("9.9.9.9", "149.112.112.112"),
            "adguard" to listOf("94.140.14.14", "94.140.15.15")
        )

        /** DNS servers pushed to the TUN. "Block ads" forces AdGuard DNS (ad/tracker filtering). */
        fun dnsServers(ctx: Context): List<String> {
            val ui = UiPrefs(ctx)
            if (ui.get("blockads")) return DNS.getValue("adguard")
            return DNS[ui.str("dns", "cloudflare")] ?: DNS.getValue("cloudflare")
        }

        fun mtu(ctx: Context): Int = UiPrefs(ctx).str("mtu", "1500").toIntOrNull()?.coerceIn(1280, 1500) ?: 1500

        private val LAN = listOf(
            "10.0.0.0" to 8, "172.16.0.0" to 12, "192.168.0.0" to 16, "169.254.0.0" to 16
        )

        private fun ip(s: String): Long = s.split(".").fold(0L) { a, b -> a * 256 + b.toLong() }
        private fun str(v: Long) = "${v shr 24 and 255}.${v shr 16 and 255}.${v shr 8 and 255}.${v and 255}"

        /** base minus ex, as a list of (network, prefix) */
        private fun subtract(base: Pair<Long, Int>, ex: Pair<Long, Int>): List<Pair<Long, Int>> {
            val (bn, bp) = base
            val (en, ep) = ex
            val bEnd = bn + (1L shl (32 - bp)) - 1
            val eEnd = en + (1L shl (32 - ep)) - 1
            if (eEnd < bn || en > bEnd) return listOf(base)
            if (en <= bn && eEnd >= bEnd) return emptyList()
            val np = bp + 1
            val half = 1L shl (32 - np)
            return subtract(bn to np, ex) + subtract((bn + half) to np, ex)
        }

        /** Default route; with LAN bypass the private ranges are carved out of 0.0.0.0/0. */
        fun addRoutes(b: VpnService.Builder, ctx: Context) {
            if (!UiPrefs(ctx).get("lan")) { b.addRoute("0.0.0.0", 0); return }
            var routes = listOf(0L to 0)
            LAN.forEach { (a, pre) -> routes = routes.flatMap { subtract(it, ip(a) to pre) } }
            routes.forEach { b.addRoute(str(it.first), it.second) }
            CoreLog.add("route", "LAN bypass on: ${routes.size} routes")
        }

        /** Per-app selection. Our own app is always kept out of the tunnel. */
        fun addApps(b: VpnService.Builder, ctx: Context) {
            val r = AppRouting(ctx)
            val pkgs = r.packages.filter { it != ctx.packageName }
            when {
                r.mode == "include" && pkgs.isNotEmpty() -> {
                    var n = 0
                    pkgs.forEach { runCatching { b.addAllowedApplication(it); n++ } }
                    if (n == 0) runCatching { b.addDisallowedApplication(ctx.packageName) }
                    CoreLog.add("route", "per-app: only $n selected apps use the tunnel")
                }
                r.mode == "exclude" && pkgs.isNotEmpty() -> {
                    pkgs.forEach { runCatching { b.addDisallowedApplication(it) } }
                    runCatching { b.addDisallowedApplication(ctx.packageName) }
                    CoreLog.add("route", "per-app: ${pkgs.size} apps bypass the tunnel")
                }
                else -> runCatching { b.addDisallowedApplication(ctx.packageName) }
            }
        }
    }
}
