# Project-specific R8/ProGuard rules for Network Technician Toolkit (release build).
#
# Combined with getDefaultProguardFile("proguard-android-optimize.txt") and
# consumer ProGuard rules shipped by AndroidX/Kotlin/OkHttp/Okio libraries.
#
# R8 shrinking, code optimization, and identifier obfuscation remain ENABLED.
# Do not add -dontoptimize, -dontobfuscate, or -dontshrink.

# Preserve normalized source-file and line-number attributes for crash stack trace
# deobfuscation with app/build/outputs/mapping/release/mapping.txt while hiding
# original source file names in compiled DEX bytecode.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Explicitly preserve @JavascriptInterface methods exposed to embedded WebViews
# (PingD3LatencyChartView.onPointSelected and TracerouteD3GraphView.onNodeSelected)
# along with runtime-visible annotations required by Android WebView reflection.
-keepattributes RuntimeVisibleAnnotations
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Optional non-Android JVM TLS provider classes referenced by
# com.squareup.okhttp3:okhttp:4.10.0 inside okhttp3.internal.platform.*
# (guarded at runtime by Platform.Companion.isAndroid() -> AndroidPlatform).
# Derived strictly from R8 missing_rules.txt on 2026-12-16; none of
# BouncyCastle JSSE, Conscrypt, or OpenJSSE are present in releaseRuntimeClasspath.
# Referenced from: okhttp3.internal.platform.BouncyCastlePlatform
-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
# Referenced from: okhttp3.internal.platform.ConscryptPlatform
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier
# Referenced from: okhttp3.internal.platform.OpenJSSEPlatform
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE
