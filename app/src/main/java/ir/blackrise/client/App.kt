package ir.blackrise.client

import android.app.Application
import android.system.Os
import android.util.Log

/**
 * Must run before the sing-box (Go) core's native library initializes.
 * Go's runtime has a known bug where asynchronous goroutine preemption can
 * interrupt a cgo/JNI callback at an unsafe point and crash the whole process
 * with "fatal error: runtime: stack split at bad time" (golang/go#35439 and
 * related issues). Setting GODEBUG=asyncpreemptoff=1 in the process
 * environment before the Go runtime starts is the documented workaround.
 * It must be set here, in Application.onCreate(), because that is guaranteed
 * to run before any component (including SingBoxVpnService) can touch the
 * Libbox class and trigger System.loadLibrary of the native core.
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        CoreLog.init(this)
        VpnController.watch(this)
        try {
            Os.setenv("GODEBUG", "asyncpreemptoff=1", true)
            Log.e("BlackRiseApp", "GODEBUG set, read-back = " + System.getenv("GODEBUG"))
        } catch (e: Exception) {
            Log.e("BlackRiseApp", "Failed to set GODEBUG", e)
        }
    }
}
