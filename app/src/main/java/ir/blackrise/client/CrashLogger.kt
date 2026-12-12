package ir.blackrise.client

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File

/** Saves uncaught Java crashes and the Go core's stderr so they can be shown on next launch. */
object CrashLogger {

    fun install(ctx: Context) {
        val f = File(ctx.filesDir, "crash.log")
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { f.writeText("Thread: ${t.name}\n" + Log.getStackTraceString(e)) }
            prev?.uncaughtException(t, e)
        }
    }

    /** Returns a report if there is one, and clears it. */
    fun consume(ctx: Context): String? {
        val sb = StringBuilder()

        val crash = File(ctx.filesDir, "crash.log")
        if (crash.exists()) {
            val text = runCatching { crash.readText() }.getOrDefault("")
            if (text.isNotBlank()) sb.append("=== App crash ===\n").append(text.take(5000)).append("\n\n")
            crash.delete()
        }

        val err = File(ctx.filesDir, "stderr.log")
        if (err.exists()) {
            val text = runCatching { err.readText() }.getOrDefault("")
            if (text.isNotBlank()) sb.append("=== Core stderr ===\n").append(text.takeLast(5000))
            runCatching { err.writeText("") }
        }

        // Native crashes (C/Go SIGSEGV/SIGABRT) leave no Java trace: ask Android why the last process died.
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val prefs = ctx.getSharedPreferences("crash", Context.MODE_PRIVATE)
            val seen = prefs.getLong("lastExitTs", 0L)
            val am = ctx.getSystemService(ActivityManager::class.java)
            val bad = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5).filter {
                it.timestamp > seen && it.reason in listOf(
                    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
                    ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_ANR,
                    ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
                    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE, ApplicationExitInfo.REASON_OTHER
                )
            }
            bad.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong("lastExitTs", it).apply() }
            bad.take(2).forEach { i ->
                sb.append("=== Previous process exit ===\n")
                    .append("reason=${i.reason} status=${i.status} importance=${i.importance} desc=${i.description}\n")
                if (i.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) {
                    val trace = runCatching { i.traceInputStream?.bufferedReader()?.readText() }.getOrNull()
                    if (!trace.isNullOrBlank()) sb.append(trace.take(6000)).append("\n")
                }
                sb.append("\n")
            }
        }

        // Last lines of the persistent core log: what the app was doing right before it died.
        if (sb.isNotBlank()) {
            CoreLog.init(ctx)
            sb.append("=== Last core log lines ===\n").append(CoreLog.dump().lines().takeLast(40).joinToString("\n"))
        }

        return sb.toString().takeIf { it.isNotBlank() }
    }
}
