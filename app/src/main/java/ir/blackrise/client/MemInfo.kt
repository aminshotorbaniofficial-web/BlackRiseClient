package ir.blackrise.client

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import java.io.File

/** Live RAM of the app and of the Xray child process (read from /proc, same uid). */
object MemInfo {
    private fun rssKb(pid: String): Long = runCatching {
        File("/proc/$pid/status").readLines().firstOrNull { it.startsWith("VmRSS:") }
            ?.filter { it.isDigit() }?.toLong()
    }.getOrNull() ?: 0L

    fun read(ctx: Context): String {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val appKb = runCatching { am.getProcessMemoryInfo(intArrayOf(Process.myPid()))[0].totalPss.toLong() }.getOrDefault(0L)
        val xrayKb = runCatching {
            File("/proc").listFiles()?.filter { f -> f.name.all { it.isDigit() } }?.sumOf { d ->
                val cmd = runCatching { File(d, "cmdline").readText() }.getOrDefault("")
                if (cmd.contains("libxray")) rssKb(d.name) else 0L
            } ?: 0L
        }.getOrDefault(0L)
        val total = appKb + xrayKb
        return if (xrayKb > 0) "RAM ${total / 1024} MB  ·  app ${appKb / 1024} + Xray ${xrayKb / 1024}"
        else "RAM ${total / 1024} MB"
    }
}
