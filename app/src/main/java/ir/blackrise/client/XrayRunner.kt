package ir.blackrise.client

import android.content.Context
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Runs the Xray-core binary (shipped as lib/<abi>/libxray.so, built in CI) as a child
 * process exposing a local SOCKS5 inbound. sing-box keeps owning the TUN and forwards
 * everything to that SOCKS port, so the whole VpnService/TUN stack stays unchanged.
 *
 * Why a child process and not a second gomobile AAR: two gomobile libraries (libbox +
 * libXray) cannot live in the same app (duplicate `go.Seq` classes / two Go runtimes).
 */
object XrayRunner {
    private var proc: Process? = null

    /** Called if the Xray process exits while it is supposed to be running. */
    @Volatile var onDied: (() -> Unit)? = null

    private fun binary(ctx: Context) = File(ctx.applicationInfo.nativeLibraryDir, "libxray.so")

    fun isAvailable(ctx: Context) = binary(ctx).exists()

    fun freePort(): Int = ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { it.localPort }

    /** Starts Xray and blocks (max ~8 s) until its SOCKS port accepts connections. */
    @Synchronized
    fun start(ctx: Context, configJson: String, port: Int) {
        stop()
        val bin = binary(ctx)
        if (!bin.exists()) throw Exception("Xray binary missing in this build (libxray.so)")
        val cfg = File(ctx.filesDir, "xray.json").apply { writeText(configJson) }

        val pb = ProcessBuilder(bin.absolutePath, "run", "-c", cfg.absolutePath)
            .directory(ctx.filesDir)
            .redirectErrorStream(true)
        pb.environment()["XRAY_LOCATION_ASSET"] = ctx.filesDir.absolutePath
        val p = pb.start()
        proc = p
        CoreLog.add("xray", "started ${bin.name}, socks on 127.0.0.1:$port")

        val tail = ArrayDeque<String>()
        Thread({
            runCatching {
                p.inputStream.bufferedReader().forEachLine {
                    CoreLog.add("xray", it)
                    synchronized(tail) { tail.addLast(it); if (tail.size > 8) tail.removeFirst() }
                }
            }
            if (proc === p) {
                CoreLog.add("xray", "process exited")
                onDied?.invoke()
            }
        }, "BlackRise-XrayOut").start()

        val deadline = System.currentTimeMillis() + 8_000
        while (System.currentTimeMillis() < deadline) {
            if (!p.isAlive) {
                val why = synchronized(tail) { tail.joinToString("\n") }
                proc = null
                throw Exception("Xray exited (code ${p.exitValue()}). $why".trim())
            }
            val ok = runCatching {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 300); true }
            }.getOrDefault(false)
            if (ok) return
            Thread.sleep(150)
        }
        stop()
        throw Exception("Xray did not open its SOCKS port in time")
    }

    @Synchronized
    fun stop() {
        val p = proc ?: return
        proc = null
        runCatching { p.destroy() }
        runCatching {
            if (!p.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) p.destroyForcibly()
        }
        CoreLog.add("xray", "stopped")
    }
}
