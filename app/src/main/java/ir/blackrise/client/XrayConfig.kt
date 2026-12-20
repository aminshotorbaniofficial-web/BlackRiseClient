package ir.blackrise.client

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/**
 * Converts vless:// , vmess:// and trojan:// share links (as exported by 3x-ui / x-ui / V2Board)
 * into an Xray-core config with a single local SOCKS5 inbound. Unlike sing-box, Xray also
 * understands xhttp/splithttp, mKCP and TCP http-header obfuscation.
 */
object XrayConfig {

    fun isSupported(text: String): Boolean {
        val s = text.trim().lowercase()
        return s.startsWith("vless://") || s.startsWith("vmess://") || s.startsWith("trojan://")
    }

    fun protocolOf(text: String): String? {
        val s = text.trim().lowercase()
        return when {
            s.startsWith("vless://") -> {
                val net = Regex("[?&]type=([a-z0-9]+)").find(s)?.groupValues?.get(1)
                val sec = if ("security=reality" in s) "Reality" else if ("security=tls" in s) "TLS" else null
                listOfNotNull("VLESS", sec, net?.takeIf { it != "tcp" }?.uppercase()).joinToString(" + ")
            }
            s.startsWith("vmess://") -> "VMess"
            s.startsWith("trojan://") -> "Trojan"
            else -> null
        }
    }

    fun nameOf(text: String): String? = runCatching {
        val l = parse(text)
        l.name?.takeIf { it.isNotBlank() } ?: l.host
    }.getOrNull()

    fun portOf(text: String): Int = parse(text).port

    /** Original server host (domain or IP) from the link, for pre-resolution. */
    fun hostOf(text: String): String = parse(text).host

    /** Throws IllegalArgumentException with a readable message on bad input. */
    /** Optional tuning from Settings > Core tuning. */
    class Tune(val mux: Boolean = false, val tfo: Boolean = false, val frag: Boolean = false, val fakedns: Boolean = false)

    fun fromLink(raw: String, socksPort: Int, addressOverride: String?, tune: Tune = Tune()): String {
        val l = parse(raw)
        val addr = addressOverride ?: l.host

        val ob = JSONObject().put("tag", "proxy").put("protocol", l.proto)
        when (l.proto) {
            "vless" -> ob.put(
                "settings", JSONObject().put(
                    "vnext", JSONArray().put(
                        JSONObject().put("address", addr).put("port", l.port).put(
                            "users", JSONArray().put(
                                JSONObject().put("id", l.secret)
                                    .put("encryption", l.q["encryption"] ?: "none")
                                    .also { u -> l.q["flow"]?.let { u.put("flow", it) } }
                            )
                        )
                    )
                )
            )
            "vmess" -> ob.put(
                "settings", JSONObject().put(
                    "vnext", JSONArray().put(
                        JSONObject().put("address", addr).put("port", l.port).put(
                            "users", JSONArray().put(
                                // alterId was removed from recent Xray (AEAD only), so "aid" is ignored.
                                JSONObject().put("id", l.secret)
                                    .put("security", l.q["scy"] ?: "auto")
                            )
                        )
                    )
                )
            )
            "trojan" -> ob.put(
                "settings", JSONObject().put(
                    "servers", JSONArray().put(
                        JSONObject().put("address", addr).put("port", l.port).put("password", l.secret)
                    )
                )
            )
        }
        ob.put("streamSettings", stream(l))

        val outs = JSONArray().put(ob).put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
        run {
            val ss = ob.getJSONObject("streamSettings")
            val sock = ss.getJSONObject("sockopt")
            val net = ss.getString("network")
            val sec = ss.getString("security")
            if (tune.tfo && net in listOf("tcp", "ws", "httpupgrade", "grpc")) sock.put("tcpFastOpen", true)
            if (tune.frag && (sec == "tls" || sec == "reality") && net != "kcp") {
                sock.put("dialerProxy", "fragment")
                outs.put(
                    JSONObject().put("tag", "fragment").put("protocol", "freedom").put(
                        "settings", JSONObject().put(
                            "fragment", JSONObject().put("packets", "tlshello")
                                .put("length", "100-200").put("interval", "10-20")
                        )
                    )
                )
            }
            // Mux is incompatible with XTLS Vision flow and pointless for multiplexed transports.
            if (tune.mux && l.q["flow"].isNullOrEmpty() && net in listOf("tcp", "ws", "httpupgrade")) {
                ob.put("mux", JSONObject().put("enabled", true).put("concurrency", 8))
            }
        }

        val root = JSONObject()
            .put("log", JSONObject().put("loglevel", "warning"))
            .put(
                "inbounds", JSONArray().put(
                    JSONObject().put("tag", "socks-in").put("listen", "127.0.0.1").put("port", socksPort)
                        .put("protocol", "socks")
                        .put("settings", JSONObject().put("auth", "noauth").put("udp", true).put("ip", "127.0.0.1"))
                )
            )
            .put("outbounds", outs)
        if (tune.fakedns) {
            // Experimental: Xray answers DNS itself with fake IPs and maps them back to domains.
            outs.put(JSONObject().put("tag", "dns-out").put("protocol", "dns"))
            root.put("dns", JSONObject().put("servers", JSONArray().put("fakedns").put("1.1.1.1")).put("queryStrategy", "UseIPv4"))
            root.put("fakedns", JSONArray().put(JSONObject().put("ipPool", "198.18.0.0/15").put("poolSize", 65535)))
            root.getJSONArray("inbounds").getJSONObject(0).put(
                "sniffing", JSONObject().put("enabled", true)
                    .put("destOverride", JSONArray().put("http").put("tls").put("fakedns"))
            )
            root.put(
                "routing", JSONObject().put("domainStrategy", "AsIs").put(
                    "rules", JSONArray().put(
                        JSONObject().put("type", "field").put("network", "udp").put("port", "53").put("outboundTag", "dns-out")
                    )
                )
            )
        }
        return root.toString()
    }

    // ------------------------------------------------------------------ internals

    private class Link(
        val proto: String,
        val host: String,
        val port: Int,
        val secret: String,           // uuid / vmess id / trojan password
        val q: Map<String, String>,   // vless-style query keys, normalized for all protocols
        val name: String?
    )

    private fun parse(raw: String): Link {
        val link = raw.trim().lines().firstOrNull { it.isNotBlank() }?.trim()
            ?: throw IllegalArgumentException("empty")
        return when {
            link.startsWith("vmess://", true) -> parseVmess(link)
            link.startsWith("vless://", true) -> parseUri(link, "vless")
            link.startsWith("trojan://", true) -> parseUri(link, "trojan")
            else -> throw IllegalArgumentException("unsupported link")
        }
    }

    private fun parseUri(link: String, proto: String): Link {
        val u = Uri.parse(link)
        val host = (u.host ?: throw IllegalArgumentException("missing host")).trim('[', ']')
        val secret = u.userInfo?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException(if (proto == "trojan") "missing password" else "missing uuid")
        val q = HashMap<String, String>()
        u.queryParameterNames.forEach { k -> u.getQueryParameter(k)?.takeIf { it.isNotBlank() }?.let { q[k] = it } }
        return Link(proto, host, if (u.port > 0) u.port else 443, secret, q, u.fragment)
    }

    private fun parseVmess(link: String): Link {
        var b = link.substring("vmess://".length).trim().substringBefore('#')
        b = b.replace('-', '+').replace('_', '/')
        while (b.length % 4 != 0) b += "="
        val j = try {
            JSONObject(String(Base64.decode(b, Base64.DEFAULT), Charsets.UTF_8))
        } catch (e: Exception) {
            throw IllegalArgumentException("invalid vmess link")
        }
        val host = j.optString("add").trim('[', ']').ifBlank { throw IllegalArgumentException("missing host") }
        val id = j.optString("id").ifBlank { throw IllegalArgumentException("missing uuid") }
        val net = j.optString("net").ifBlank { "tcp" }
        val q = HashMap<String, String>()
        q["type"] = net
        q["security"] = if (j.optString("tls") == "tls") "tls" else "none"
        fun put(k: String, v: String) { if (v.isNotBlank()) q[k] = v }
        put("sni", j.optString("sni")); put("host", j.optString("host")); put("fp", j.optString("fp"))
        put("alpn", j.optString("alpn")); put("headerType", j.optString("type"))
        put("aid", j.optString("aid")); put("scy", j.optString("scy"))
        val path = j.optString("path")
        when (net) {
            "grpc" -> put("serviceName", path)
            "kcp", "mkcp" -> put("seed", path)
            else -> put("path", path)
        }
        return Link("vmess", host, j.optString("port").toIntOrNull() ?: 443, id, q, j.optString("ps"))
    }

    private fun stream(l: Link): JSONObject {
        val q = l.q
        val net = when (val t = q["type"] ?: "tcp") {
            "mkcp" -> "kcp"
            "splithttp" -> "xhttp"
            else -> t
        }
        val security = q["security"] ?: if (l.proto == "trojan") "tls" else "none"
        val sni = q["sni"] ?: (if (net != "tcp" && net != "grpc" && net != "kcp") q["host"] else null) ?: l.host
        // Never leave Host/serverName implicit: the dial address may be a pre-resolved IP.
        val hostHeader = q["host"] ?: (if (security != "none") sni else l.host)

        val s = JSONObject().put("network", net).put("security", security)
            // Keep idle connections alive through mobile-carrier NAT (idle flows are dropped after ~1 min).
            .put("sockopt", JSONObject().put("tcpKeepAliveIdle", 30).put("tcpKeepAliveInterval", 15))

        when (security) {
            "tls" -> {
                val t = JSONObject().put("serverName", sni)
                q["fp"]?.let { t.put("fingerprint", it) }
                q["alpn"]?.let { t.put("alpn", JSONArray(it.split(",").map { a -> a.trim() })) }
                if (q["allowInsecure"] == "1" || q["insecure"] == "1") t.put("allowInsecure", true)
                s.put("tlsSettings", t)
            }
            "reality" -> {
                val pbk = q["pbk"] ?: throw IllegalArgumentException("missing Reality public key (pbk)")
                val r = JSONObject().put("serverName", sni)
                    .put("fingerprint", q["fp"] ?: "chrome")
                    .put("publicKey", pbk)
                    .put("shortId", q["sid"] ?: "")
                q["spx"]?.let { r.put("spiderX", it) }
                s.put("realitySettings", r)
            }
            "none" -> {}
            else -> throw IllegalArgumentException("unsupported security: $security")
        }

        when (net) {
            "tcp" -> if (q["headerType"] == "http") {
                val req = JSONObject()
                    .put("path", JSONArray((q["path"] ?: "/").split(",")))
                    .put("headers", JSONObject().put("Host", JSONArray(hostHeader.split(","))))
                s.put(
                    "tcpSettings",
                    JSONObject().put("header", JSONObject().put("type", "http").put("request", req))
                )
            }
            "ws" -> s.put(
                "wsSettings",
                JSONObject().put("path", q["path"] ?: "/").put("headers", JSONObject().put("Host", hostHeader))
            )
            "grpc" -> s.put(
                "grpcSettings",
                JSONObject().put("serviceName", q["serviceName"] ?: "")
                    .put("multiMode", q["mode"] == "multi")
                    .also { g -> q["authority"]?.let { g.put("authority", it) } }
            )
            "httpupgrade" -> s.put(
                "httpupgradeSettings",
                JSONObject().put("path", q["path"] ?: "/").put("host", hostHeader)
            )
            "xhttp" -> {
                val x = JSONObject().put("path", q["path"] ?: "/").put("host", hostHeader)
                q["mode"]?.let { x.put("mode", it) }
                q["extra"]?.let { e -> runCatching { JSONObject(e) }.getOrNull()?.let { x.put("extra", it) } }
                s.put("xhttpSettings", x)
            }
            "kcp" -> s.put(
                "kcpSettings",
                JSONObject().put("header", JSONObject().put("type", q["headerType"] ?: "none"))
                    .also { k -> q["seed"]?.let { k.put("seed", it) } }
            )
            else -> throw IllegalArgumentException("unsupported transport: $net")
        }
        return s
    }
}
