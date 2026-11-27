# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Supplied by the patched boot framework. The app compiles against
# KaoriosFramework is supplied by the ROM boot classpath and must never be packaged in the Toolbox APK.
-dontwarn com.kousei.framework.**
-dontwarn android.security.kaorios.**

# JNI_OnLoad registers this bridge by exact class and method descriptors.
-keep class com.kousei.kaorios.nativebridge.NativeToolbox { *; }

# Keep @JavascriptInterface methods and WebUI bridge for KernelSU module WebViews.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.kousei.kaorios.ui.webui.KsuWebViewBridge { *; }

# Payload Dumper (protobuf lite)
-keep class chromeos_update_engine.** { *; }

# WorkManager (Room): impl package — R8 must not strip ctor used via reflection
-keep class androidx.work.impl.** { *; }

# -----------------------------------------------------------------------------
# Shizuku command runner service
# -----------------------------------------------------------------------------
# Shizuku resolves the user-service class by its FQCN at bind time and instantiates
# it reflectively with a (Context) constructor in a remote process. The class is
# not referenced from the manifest, so without these rules R8 strips it and
# Shizuku.bindUserService silently fails — making FPS / RAM read 0 in release.
-keep class com.kousei.kaorios.shizuku.CommandRunnerService {
    <init>(android.content.Context);
    *;
}
# AIDL-generated interface + Stub/Proxy must keep their original signatures so
# the binder transaction codes line up between caller and remote service.
-keep class com.kousei.kaorios.shizuku.ICommandRunner { *; }
-keep class com.kousei.kaorios.shizuku.ICommandRunner$* { *; }

# Shizuku API/provider library — keep entry points used via JNI/reflection.
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }
-dontwarn rikka.shizuku.**

# AIDL stubs in general implement android.os.IInterface — never rename their
# transact / onTransact wiring.
-keep class * implements android.os.IInterface { *; }

# Google Play Integrity SDK
-keep class com.google.android.play.core.integrity.** { *; }
-keep interface com.google.android.play.core.integrity.** { *; }
-dontwarn com.google.android.play.core.integrity.**
-keep class com.google.android.play.integrity.internal.** { *; }
-dontwarn com.google.android.play.integrity.internal.**
