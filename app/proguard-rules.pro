# AURA slim release — R8 / ProGuard rules.
# Every rule below is grounded in code actually present in this repo
# (verified 2026-12-07 against app/src/main, mcp-server/src/main and
# AndroidManifest.xml). Libraries that ship their own consumer rules
# (OkHttp, Retrofit, Room, Hilt, Firebase, Compose, Ktor, MCP SDK,
# kotlinx-serialization, Lottie, ZXing, WorkManager, ML Kit) are NOT
# repeated here except where this app's own classes need them.

-keepattributes Signature
-keepattributes *Annotation*
-keepattributes InnerClasses

# --- App entry points (AndroidManifest.xml, MainActivity.kt) ---
-keep class com.aura.aura_ui.AuraApplication { *; }
-keep class com.aura.aura_ui.MainActivity { *; }

# --- Manifest components the Android system loads by class name ---
# (accessibility / IME / notification-listener services, overlay and
# foreground services, activities, receivers — all in AndroidManifest.xml).
# AGP already keeps manifest components; these are belt-and-suspenders.
-keep class com.aura.aura_ui.accessibility.AuraAccessibilityService { *; }
-keep class com.aura.aura_ui.accessibility.ScreenCapturePermissionActivity { *; }
-keep class com.aura.aura_ui.ime.AuraKeyboardService { *; }
-keep class com.aura.aura_ui.notifications.AuraNotificationListenerService { *; }
-keep class com.aura.aura_ui.overlay.AuraOverlayService { *; }
-keep class com.aura.aura_ui.overlay.VisualFeedbackOverlayService { *; }
-keep class com.aura.aura_ui.overlay.AssistActivity { *; }
-keep class com.aura.aura_ui.overlay.OverlayFixActivity { *; }
-keep class com.aura.aura_ui.services.AssistantForegroundService { *; }
-keep class com.aura.aura_ui.services.WakeWordListeningService { *; }
-keep class com.aura.aura_ui.services.keepawake.ScreenWakeActivity { *; }
-keep class com.aura.aura_ui.agent.memory.ReminderReceiver { *; }
-keep class com.aura.aura_ui.receivers.BootReceiver { *; }

# --- Hilt (AuraApplication is @HiltAndroidApp; @AndroidEntryPoint on
# MainActivity and others; Hilt also ships its own consumer rules) ---
-keep @dagger.hilt.android.HiltAndroidApp class * { *; }
-keep @dagger.hilt.android.AndroidEntryPoint class * { *; }

# --- Room (data/database/AuraDatabase.kt @Database; DAOs AudioDao,
# AuraContactDao, SttCorrectionDao; entities AuraContactEntity,
# SttCorrectionEntity; Room also ships consumer rules) ---
-keep class com.aura.aura_ui.data.database.AuraDatabase { *; }
-keep @androidx.room.Dao class * { *; }
-keep @androidx.room.Entity class * { *; }
-keep class * extends androidx.room.RoomDatabase { *; }

# --- Gson DTOs (Retrofit converter-gson 2.9.0; DTOs in data/Command.kt
# and data/network/ApiModels.kt — TaskRequestDto, TaskResponseDto,
# IntentDto, HealthResponseDto, ConfigurationDto, ...). Gson reads
# fields by reflection, so keep the DTO classes and their fields. ---
-keepclassmembers class com.aura.aura_ui.data.** {
    <fields>;
}
-keep class com.aura.aura_ui.data.network.** { *; }

# --- kotlinx-serialization (13 files with @Serializable in
# com.aura.aura_ui.agent.ledger, agent.llm, agent.mcpbridge.client,
# agent.memory, agent.skills, eval, mcp.log; com.aura.mcp serializers
# are kept by mcp-server/consumer-rules.pro) ---
-dontnote kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.aura.aura_ui.**$$serializer { *; }
-keepclassmembers class com.aura.aura_ui.** { *** Companion; }
-keepclasseswithmembers class com.aura.aura_ui.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# --- sherpa-onnx wake-word JNI (com.k2fsa.sherpa.onnx.* imported in
# voice/MoonshineStt.kt, SherpaKwsWakeWordDetector.kt, ...; the AAR
# bundles libsherpa-onnx-jni.so per ABI) ---
-keep class com.k2fsa.sherpa.onnx.** { *; }

# --- ONNX Runtime (com.microsoft.onnxruntime:onnxruntime-android:1.19.0,
# OmniParser perception; OrtEnvironment loads native code by name) ---
-keep class ai.onnxruntime.** { *; }

# --- Ktor OkHttp engine (ktor-client-okhttp, constructed directly;
# mcp-server consumer rules already keep io.ktor.** — repeated here
# so the app module keeps the engine even if module rules change) ---
-keep class io.ktor.client.engine.okhttp.** { *; }

# --- ML Kit text recognition (com.google.mlkit:text-recognition:16.0.1) ---
-keep class com.google.mlkit.vision.text.** { *; }

# --- BouncyCastle (bcpkix-jdk18on 1.77, self-signed certs for the MCP
# server TLS; JCA providers load implementation classes by name) ---
-keep class org.bouncycastle.** { *; }

# --- ZXing QR rendering (com.google.zxing:core:3.5.3, pairing UI) ---
-keep class com.google.zxing.** { *; }

# --- Lottie (com.airbnb.android:lottie:6.1.0) ---
-keep class com.airbnb.lottie.** { *; }

# --- Ktor server JDK-only references (run 47809653277: R8 failed on
# "Missing class" errors for these three) ---
# Ktor's server code references desktop-JDK classes that do not exist on
# Android and are never executed on-device:
#   * com.sun.nio.file.SensitivityWatchEventModifier — referenced from
#     io.ktor.server.http.content.ReloadingZipFileSystem (static-content
#     hot reload; desktop file watching only, unused on Android).
#   * java.lang.management.ManagementFactory / RuntimeMXBean — referenced
#     from io.ktor.util.debug.IntellijIdeaDebugDetector (IDE-debugger
#     detection; never runs on a phone).
# -dontwarn only silences R8's missing-class error for these; it changes
# no runtime behaviour and keeps nothing extra.
-dontwarn com.sun.nio.file.**
-dontwarn java.lang.management.**

# --- v15 additions: manifest components added after the 2026-12-07 audit ---
# (QS tile, Remote SMS receivers/service, routine alarm receiver — all in
# AndroidManifest.xml; AGP keeps manifest components, belt-and-suspenders
# like the block above. NOTE: R8/minify stays OFF in build.gradle.kts until
# these rules are proven on a real device — do not enable from here.)
-keep class com.aura.aura_ui.services.AuraTileService { *; }
-keep class com.aura.aura_ui.sms.SmsReceiver { *; }
-keep class com.aura.aura_ui.sms.SmsStatusReceiver { *; }
-keep class com.aura.aura_ui.sms.RemoteSmsRetryReceiver { *; }
-keep class com.aura.aura_ui.sms.BootReceiver { *; }
-keep class com.aura.aura_ui.sms.TelegramCommandService { *; }
-keep class com.aura.aura_ui.intelligence.RoutineReceiver { *; }

# --- WorkManager workers (instantiated by class name from the work DB;
# WorkManager ships consumer rules for its own classes, but the app's
# worker subclasses must keep their (Context, WorkerParameters) ctor) ---
-keep class * extends androidx.work.ListenableWorker {
    <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.aura.aura_ui.agent.memory.MemoryConsolidationWorker { *; }
-keep class com.aura.aura_ui.mcp.log.McpLogCleanupWorker { *; }
-keep class com.aura.aura_ui.intelligence.IntelligenceWorker { *; }

# --- Koog agents (ai.koog:koog-agents; heavy reflection/serialization in
# the agent graph + tool registry — keep whole until a staged R8 pass can
# prove narrower rules on-device) ---
-keep class ai.koog.** { *; }
-dontwarn ai.koog.**

# --- v19 audit additions (R8 still OFF — these only prepare the rules) ---
# Manifest components added after the v15 block above. AGP keeps manifest
# components by itself; belt-and-suspenders, same as the earlier blocks.
-keep class com.aura.aura_ui.automation.registry.AppPackageChangeReceiver { *; }
-keep class com.aura.aura_ui.callcontrol.IrisCallStateReceiver { *; }
-keep class com.aura.aura_ui.livevision.CameraVisionActivity { *; }
-keep class com.aura.aura_ui.presence.wallpaper.IrisWallpaperService { *; }

# WebRTC (stream-webrtc-android, the PC-link DataChannel): JNI entry points and
# observer callbacks are reached by name from native code.
-keep class org.webrtc.** { *; }
-dontwarn org.webrtc.**

# Enums persisted or sent by name (Toolset groups in the trusted-clients ledger,
# MCP scope names): keep values()/valueOf() so name round-trips survive R8.
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Crashlytics symbolication: keep source file + line numbers in stack traces.
-keepattributes SourceFile,LineNumberTable
