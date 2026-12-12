package ir.blackrise.client

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** Converts vless:// and hy2:// share links into a full sing-box (v1.10) TUN config. */
object SingBoxConfig {

    /** Links the sing-box core itself can dial. */
    fun isLink(text: String): Boolean {
        val s = text.trim().lowercase()
        return s.startsWith("vless://") || s.startsWith("hy2://") ||
            s.startsWith("hysteria2://") || s.startsWith("{")
    }

    fun protocolOf(text: String): String {
        val s = text.trim().lowercase()
        return when {
            s.startsWith("vless://") -> if ("security=reality" in s) "VLESS + Reality" else "VLESS"
            s.startsWith("hy2://") || s.startsWith("hysteria2://") -> "Hysteria2"
            s.startsWith("{") -> "sing-box"
            else -> "WireGuard"
        }
    }

    fun nameOf(text: String): String? = runCatching {
        val s = text.trim().lines().first { it.isNotBlank() }.trim()
        if (s.startsWith("{")) null else Uri.parse(s).fragment?.takeIf { it.isNotBlank() }
            ?: Uri.parse(s).host
    }.getOrNull()

    /**
     * TUN config whose only outbound is a local SOCKS5 proxy (the Xray child process).
     * sing-box keeps owning the TUN / DNS hijack; Xray does the actual protocol work.
     */
    fun viaSocks(port: Int): String = wrap(
        JSONObject().put("type", "socks").put("tag", "proxy")
            .put("server", "127.0.0.1").put("server_port", port).put("version", "5"),
        // gVisor = fully userspace TCP/UDP. The "system"/"mixed" stacks terminate TCP in a kernel
        // socket owned by this app; in Xray mode the app is excluded from the VPN, so the SYN-ACK
        // of that socket leaves via the physical network instead of the tun and no TCP flow ever
        // completes (only DNS/UDP worked in the logs).
        stack = "gvisor"
    )

    /** Throws IllegalArgumentException with a readable message on bad input. */
    fun fromLink(raw: String, serverIp: String? = null): String {
        val link = raw.trim().lines().firstOrNull { it.isNotBlank() }?.trim()
            ?: throw IllegalArgumentException("empty")
        val lower = link.lowercase()
        val outbound = when {
            lower.startsWith("vless://") -> vless(Uri.parse(link), serverIp)
            lower.startsWith("hy2://") || lower.startsWith("hysteria2://") -> hy2(Uri.parse(link), serverIp)
            link.startsWith("{") -> JSONObject(link).put("tag", "proxy")
            else -> throw IllegalArgumentException("unsupported link")
        }
        return wrap(outbound)
    }

    /** Server host of a vless/hy2 link (null for raw JSON outbounds). */
    fun hostOfLink(text: String): String? = runCatching {
        val l = text.trim().lines().first { it.isNotBlank() }.trim()
        if (l.startsWith("{")) null else hostOf(Uri.parse(l))
    }.getOrNull()

    private fun hostOf(u: Uri): String =
        (u.host ?: throw IllegalArgumentException("missing host")).trim('[', ']')

    private fun vless(u: Uri, ip: String?): JSONObject {
        fun q(k: String): String? = u.getQueryParameter(k)?.takeIf { it.isNotBlank() }

        val uuid = u.userInfo?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("missing uuid")
        val o = JSONObject()
            .put("type", "vless")
            .put("tag", "proxy")
            .put("server", ip ?: hostOf(u))
            .put("server_port", if (u.port > 0) u.port else 443)
            .put("uuid", uuid)
            .put("packet_encoding", "xudp")
        q("flow")?.let { o.put("flow", it) }

        val security = q("security") ?: "none"
        if (security == "tls" || security == "reality") {
            val tls = JSONObject().put("enabled", true)
            tls.put("server_name", q("sni") ?: q("host") ?: hostOf(u))
            if (q("allowInsecure") == "1" || q("insecure") == "1") tls.put("insecure", true)
            q("alpn")?.let { tls.put("alpn", JSONArray(it.split(","))) }
            val fp = q("fp") ?: if (security == "reality") "chrome" else null
            fp?.let { tls.put("utls", JSONObject().put("enabled", true).put("fingerprint", it)) }
            if (security == "reality") {
                val pbk = q("pbk") ?: throw IllegalArgumentException("missing Reality public key (pbk)")
                tls.put(
                    "reality",
                    JSONObject().put("enabled", true).put("public_key", pbk).put("short_id", q("sid") ?: "")
                )
            }
            o.put("tls", tls)
        }

        when (val type = q("type") ?: "tcp") {
            "tcp" -> {}
            "ws" -> {
                val t = JSONObject().put("type", "ws").put("path", q("path") ?: "/")
                (q("host") ?: if (ip != null) hostOf(u) else null)?.let { t.put("headers", JSONObject().put("Host", it)) }
                o.put("transport", t)
            }
            "grpc" -> o.put(
                "transport",
                JSONObject().put("type", "grpc").put("service_name", q("serviceName") ?: "")
            )
            "httpupgrade" -> {
                val t = JSONObject().put("type", "httpupgrade").put("path", q("path") ?: "/")
                (q("host") ?: if (ip != null) hostOf(u) else null)?.let { t.put("host", it) }
                o.put("transport", t)
            }
            else -> throw IllegalArgumentException("unsupported transport: $type")
        }
        return o
    }

    private fun hy2(u: Uri, ip: String?): JSONObject {
        fun q(k: String): String? = u.getQueryParameter(k)?.takeIf { it.isNotBlank() }

        val password = u.userInfo?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("missing password")
        val o = JSONObject()
            .put("type", "hysteria2")
            .put("tag", "proxy")
            .put("server", ip ?: hostOf(u))
            .put("server_port", if (u.port > 0) u.port else 443)
            .put("password", password)
        if (q("obfs") == "salamander") {
            o.put(
                "obfs",
                JSONObject().put("type", "salamander").put("password", q("obfs-password") ?: "")
            )
        }
        val tls = JSONObject().put("enabled", true).put("alpn", JSONArray(listOf("h3")))
        (q("sni") ?: if (ip != null) hostOf(u) else null)?.let { tls.put("server_name", it) }
        if (q("insecure") == "1") tls.put("insecure", true)
        o.put("tls", tls)
        return o
    }

    private fun wrap(outbound: JSONObject, stack: String = "gvisor"): String {
        // DNS: queries are answered by a DoH server reached THROUGH the proxy. The previous
        // version sent them out "direct" (outside the tunnel), which is blocked / poisoned on
        // many networks and makes every domain fail to resolve although the tunnel is up.
        // Server names of outbounds (the proxy host itself) are resolved with the system
        // resolver ("local"), which is the only path that works before the tunnel is up.
        val cfg = JSONObject(
            """
            {
              "log": { "level": "info", "timestamp": true },
              "dns": {
                "servers": [
                  { "tag": "remote", "address": "https://1.1.1.1/dns-query", "detour": "proxy" },
                  { "tag": "local", "address": "local" }
                ],
                "rules": [ { "outbound": "any", "server": "local" } ],
                "final": "remote",
                "strategy": "ipv4_only"
              },
              "inbounds": [
                {
                  "type": "tun",
                  "tag": "tun-in",
                  "inet4_address": "172.19.0.1/30",
                  "mtu": 1400,
                  "auto_route": true,
                  "strict_route": true,
                  "stack": "$stack",
                  "sniff": true
                }
              ],
              "outbounds": [
                { "type": "direct", "tag": "direct" },
                { "type": "block", "tag": "block" },
                { "type": "dns", "tag": "dns-out" }
              ],
              "route": {
                "auto_detect_interface": true,
                "final": "proxy",
                "rules": [
                  { "protocol": "dns", "outbound": "dns-out" },
                  { "network": "udp", "port": 443, "outbound": "block" },
                  { "ip_is_private": true, "outbound": "direct" }
                ]
              }
            }
            """.trimIndent()
        )
        // Keep "direct"/"block"/"dns-out" and add the proxy outbound.
        cfg.getJSONArray("outbounds").put(outbound)
        return cfg.toString()
    }
}
