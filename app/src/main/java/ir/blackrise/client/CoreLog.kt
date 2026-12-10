package ir.blackrise.client

import android.content.Context
import android.util.Log
import java.io.File

/**
 * In-app log shared by sing-box, Xray and the service glue. Kept in memory (ring buffer)
 * and mirrored to filesDir/core.log so it survives a process death and can be shown
 * from Settings > Core > Logs.
 */
object CoreLog {
    private const val MAX_LINES = 600
    private const val MAX_FILE = 200_000L
    private val lines = ArrayDeque<String>()
    private var file: File? = null

    @Synchronized
    fun init(ctx: Context) {
        if (file != null) return
        val f = File(ctx.filesDir, "core.log")
        file = f
        // Keep the previous session's tail so a crash can be diagnosed after restart.
        runCatching {
            if (f.exists() && f.length() > MAX_FILE) f.writeText(f.readText().takeLast((MAX_FILE / 2).toInt()))
            if (f.exists()) f.readLines().takeLast(MAX_LINES).forEach { lines.addLast(it) }
        }
    }

    @Synchronized
    fun add(tag: String, msg: String) {
        val line = "${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())} [$tag] $msg"
        Log.i("BlackRise", line)
        lines.addLast(line)
        while (lines.size > MAX_LINES) lines.removeFirst()
        runCatching { file?.appendText(line + "\n") }
    }

    @Synchronized
    fun dump(): String = lines.joinToString("\n").ifBlank { "(empty)" }

    @Synchronized
    fun clear() {
        lines.clear()
        runCatching { file?.writeText("") }
    }
}
