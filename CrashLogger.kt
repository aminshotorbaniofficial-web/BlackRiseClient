package ir.blackrise.client

import android.content.Context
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

        return sb.toString().takeIf { it.isNotBlank() }
    }
}
