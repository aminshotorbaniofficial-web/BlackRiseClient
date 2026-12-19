-keep class com.wireguard.** { *; }

-keep class ir.blackrise.client.TProxyService { *; }
-keepclasseswithmembernames class * { native <methods>; }

# --- release (R8) ---
# sing-box core (gomobile): Java side is called from native code / via reflection
-keep class io.nekohasekai.libbox.** { *; }
-keep class go.** { *; }
-dontwarn io.nekohasekai.libbox.**
-dontwarn go.**
# our own code (services are called by name from native/JNI and the manifest)
-keep class ir.blackrise.client.** { *; }
# ZXing scanner
-keep class com.journeyapps.barcodescanner.** { *; }
-dontwarn com.google.zxing.**
-dontwarn javax.annotation.**
-dontwarn org.slf4j.**
