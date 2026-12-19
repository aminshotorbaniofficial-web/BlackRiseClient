package ir.blackrise.client

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Export / import servers, subscriptions and settings as one JSON file. */
object Backup {
    fun export(ctx: Context): String {
        val store = ConfigStore(ctx)
        val ui = UiPrefs(ctx)
        val r = AppRouting(ctx)
        val root = JSONObject().put("v", 1)
        root.put("profiles", JSONArray().also { a ->
            store.load().forEach { a.put(JSONObject().put("name", it.name).put("config", it.config).put("sub", it.sub)) }
        })
        root.put("subs", JSONArray().also { a ->
            store.loadSubs().forEach {
                a.put(JSONObject().put("name", it.name).put("url", it.url).put("updated", it.updated).put("count", it.count))
            }
        })
        val flags = JSONObject()
        UiPrefs.DEFAULTS.keys.forEach { flags.put(it, ui.get(it)) }
        root.put("flags", flags)
        root.put("dns", ui.str("dns", "cloudflare")).put("mtu", ui.str("mtu", "1500"))
        root.put("core", store.core).put("lang", store.language).put("theme", store.theme)
        root.put("autoHours", store.autoHours)
        root.put("routeMode", r.mode).put("routeApps", JSONArray(r.packages.toList()))
        return root.toString(2)
    }

    /** Returns the number of imported servers, or throws. */
    fun import(ctx: Context, text: String): Int {
        val o = JSONObject(text)
        require(o.optInt("v", 0) == 1) { "unknown backup format" }
        val store = ConfigStore(ctx)
        val ui = UiPrefs(ctx)
        val r = AppRouting(ctx)
        val pa = o.getJSONArray("profiles")
        val profiles = (0 until pa.length()).map {
            val x = pa.getJSONObject(it); Profile(x.getString("name"), x.getString("config"), x.optString("sub", ""))
        }
        store.save(profiles)
        store.selected = 0
        val sa = o.optJSONArray("subs") ?: JSONArray()
        store.saveSubs((0 until sa.length()).map {
            val x = sa.getJSONObject(it)
            Sub(x.getString("name"), x.getString("url"), x.optLong("updated", 0L), x.optInt("count", 0))
        })
        o.optJSONObject("flags")?.let { f -> UiPrefs.DEFAULTS.keys.forEach { k -> if (f.has(k)) ui.set(k, f.getBoolean(k)) } }
        ui.setStr("dns", o.optString("dns", "cloudflare")); ui.setStr("mtu", o.optString("mtu", "1500"))
        store.core = o.optString("core", "auto"); store.language = o.optString("lang", store.language)
        store.theme = o.optInt("theme", store.theme); store.autoHours = o.optInt("autoHours", 12)
        r.mode = o.optString("routeMode", "all")
        o.optJSONArray("routeApps")?.let { a -> r.packages = (0 until a.length()).map { a.getString(it) }.toSet() }
        return profiles.size
    }
}
