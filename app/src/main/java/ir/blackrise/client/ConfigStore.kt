package ir.blackrise.client

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Profile(val name: String, val config: String, val sub: String = "")

data class Sub(
    val name: String, val url: String, val updated: Long = 0L, val count: Int = 0,
    val used: Long = 0L, val total: Long = 0L, val expire: Long = 0L
)

class ConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences("blackrise", Context.MODE_PRIVATE)

    fun load(): List<Profile> = runCatching {
        val arr = JSONArray(prefs.getString("profiles", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Profile(o.getString("name"), o.getString("config"), o.optString("sub", ""))
        }
    }.getOrDefault(emptyList())

    fun save(list: List<Profile>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("name", it.name).put("config", it.config).put("sub", it.sub)) }
        prefs.edit().putString("profiles", arr.toString()).apply()
    }

    var selected: Int
        get() = prefs.getInt("selected", 0)
        set(v) { prefs.edit().putInt("selected", v).apply() }

    var language: String
        get() = prefs.getString("lang", "FA") ?: "FA"
        set(v) { prefs.edit().putString("lang", v).apply() }

    /** "auto" (default), "xray" or "singbox": which core dials VLESS/VMess/Trojan links. */
    var core: String
        get() = prefs.getString("core", "auto") ?: "auto"
        set(v) { prefs.edit().putString("core", v).apply() }

    var theme: Int
        get() = prefs.getInt("theme", 1)
        set(v) { prefs.edit().putInt("theme", v).apply() }

    fun loadSubs(): List<Sub> = runCatching {
        val arr = JSONArray(prefs.getString("subs", "[]"))
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Sub(
                o.getString("name"), o.getString("url"), o.optLong("updated", 0L), o.optInt("count", 0),
                o.optLong("used", 0L), o.optLong("total", 0L), o.optLong("expire", 0L)
            )
        }
    }.getOrDefault(emptyList())

    fun saveSubs(list: List<Sub>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("name", it.name).put("url", it.url).put("updated", it.updated).put("count", it.count)
                .put("used", it.used).put("total", it.total).put("expire", it.expire))
        }
        prefs.edit().putString("subs", arr.toString()).apply()
    }

    /** Auto-update interval in hours (0 = off). */
    var autoHours: Int
        get() = prefs.getInt("auto_hours", 12)
        set(v) { prefs.edit().putInt("auto_hours", v).apply() }
}
