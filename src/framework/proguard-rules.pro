# Keep the framework interface class and its public methods
-keep class com.kousei.framework.KaoriosFramework {public <methods>;}
# App reads these snapshot types across the APK/boot DEX boundary.
-keep class com.kousei.framework.KaoriosFramework$InstalledAppEntry { *; }
-keep class com.kousei.framework.KaoriosFramework$InstalledAppsSnapshot { *; }
# Return type of the public facade method getHideConfig; renaming it makes that
# descriptor unresolvable for every caller compiled against the boot API stub.
-keep class com.kousei.framework.KaoriosFramework$HideConfig { *; }
-keep class android.security.kaorios.KaoriosHook {public <methods>;}

# Toolbox calls these boot APIs across the APK/DEX boundary.
# Final ROM artifact verification requires these runtime class identities.
-keep class android.security.kaorios.settings.AdvancedPolicyService { *; }
-keep class android.security.kaorios.settings.AdvancedPolicySnapshot { *; }
-keep class android.security.kaorios.settings.AdvancedPolicyClient { *; }
-keep class android.security.kaorios.settings.AdvancedPolicyClient$* { *; }
-keep class android.security.kaorios.settings.AdvancedPolicyRuntimeStatus { *; }
-keep class android.security.kaorios.settings.AdvancedPolicyRuntimeStatus$* { *; }
-keep interface android.security.kaorios.settings.IAdvancedPolicyService { *; }
-keep class android.security.kaorios.settings.IAdvancedPolicyService$* { *; }
-keep class android.security.kaorios.settings.SettingDecisionParcel { *; }
-keep class android.security.kaorios.settings.SettingDecisionParcel$* { *; }
-keep class android.security.kaorios.settings.ServiceManagerBridge { *; }

# PifNative diagnostic API: app process loads via Class.forName in PlayIntegrityToolScreen;
# framework.jar is on bootclasspath on device, so the class must survive R8 in the payload DEX.
-keep class android.security.kaorios.PifNative { *; }
-keep class android.security.kaorios.PifNative$* { *; }
-keep class android.security.kaorios.PifNativeStatus { *; }
-keep class android.security.kaorios.PifNativeStatus$* { *; }

# Native PIF installer: nativeInstallPif is bound by JVM class name to
# Java_android_security_kaorios_KaoriosPifInstaller_nativeInstallPif in
# libkaoripif.so. Renaming the class makes that lookup fail and every install
# silently degrades to the Java fallback.
-keep class android.security.kaorios.KaoriosPifInstaller { *; }

# Gom toàn bộ các class vào package chung
-repackageclasses 'com.kousei.framework'
-allowaccessmodification

# Bỏ qua cảnh báo thiếu các lớp hệ thống của Android
-dontwarn com.android.server.**
-keep class com.android.server.** { *; }

# BouncyCastle rulesp
-dontwarn org.bouncycastle.**
# R8: keep bundled BC JCA SPIs used by KeyPairGenerator(EC|RSA, BouncyCastleProvider)
# -keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
# -keep class org.bouncycastle.jcajce.provider.** { *; }

# Giữ lại các annotation cho LSParanoid và Reflection
-keepattributes *Annotation*,Signature,EnclosingMethod

# Nếu bạn dùng lsparanoid, hãy giữ lại các class có annotation này
-keep @org.lsposed.lsparanoid.Obfuscate class * { *; }
