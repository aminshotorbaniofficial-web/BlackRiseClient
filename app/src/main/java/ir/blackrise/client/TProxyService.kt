package ir.blackrise.client

/**
 * JNI bridge to hev-socks5-tunnel (tun2socks, built in CI as libhev-socks5-tunnel.so).
 * The class name/package must match -DPKGNAME=ir/blackrise/client used when building it:
 * the native side registers these four methods in JNI_OnLoad.
 */
class TProxyService private constructor() {
    companion object {
        @JvmStatic
        @Suppress("FunctionName")
        private external fun TProxyStartService(configPath: String, fd: Int): Boolean

        @JvmStatic
        @Suppress("FunctionName")
        private external fun TProxyStopService(): Boolean

        @JvmStatic
        @Suppress("FunctionName")
        private external fun TProxyIsRunning(): Boolean

        // Must exist even though unused: hev's JNI_OnLoad registers all FOUR natives in one
        // RegisterNatives call, and a missing method makes the whole library load fail with a
        // pending NoSuchMethodError (-> native abort on the next JNI call).
        @JvmStatic
        @Suppress("FunctionName")
        private external fun TProxyGetStats(): LongArray?

        private var loaded = false

        @Synchronized
        fun load(): Boolean {
            if (!loaded) loaded = runCatching { System.loadLibrary("hev-socks5-tunnel") }.isSuccess
            return loaded
        }

        fun start(configPath: String, fd: Int): Boolean = load() && TProxyStartService(configPath, fd)
        fun stop() { if (loaded) runCatching { TProxyStopService() } }
        fun isRunning(): Boolean = loaded && runCatching { TProxyIsRunning() }.getOrDefault(false)
    }
}
