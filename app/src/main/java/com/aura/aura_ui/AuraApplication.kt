package com.aura.aura_ui

import android.app.Application
import com.aura.aura_ui.audio.RecordableVoiceStore
import com.aura.aura_ui.remote.DeviceRegistry
import com.aura.aura_ui.remote.RemoteGateManager
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.google.firebase.installations.FirebaseInstallations
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class AuraApplication : Application() {

    @Inject lateinit var remoteGateManager: RemoteGateManager
    @Inject lateinit var deviceRegistry: DeviceRegistry

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Record the last uncaught crash to a local file before delegating
        // to the default handler, so a device crash (e.g. mid-permission-
        // flow) leaves diagnosable evidence instead of a silent exit.
        runCatching {
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                runCatching {
                    // Capped + redacted: exception messages can carry
                    // tokens/URLs, and an unbounded trace bloats storage.
                    val trace = com.aura.aura_ui.utils.LogRedactor.redact(
                        android.util.Log.getStackTraceString(error),
                    ).take(32_000)
                    java.io.File(filesDir, "last_crash.log").writeText(
                        "thread=" + thread.name.take(80) + "\n" + trace,
                    )
                }
                previous?.uncaughtException(thread, error)
            }
        }
        // Every non-essential launch init below is runCatching-guarded: a failure in
        // diagnostics/gate/voice hydration (e.g. Firebase not initialising under a
        // placeholder google-services.json) must never crash the process at launch.
        // Before anything can log an event: applies the diagnostics switch to Analytics/Crashlytics.
        runCatching { com.aura.aura_ui.data.preferences.DiagnosticsStore.hydrate(this) }
        runCatching { com.aura.aura_ui.voice.RomanticNiNiSound.hydrate(this) }
        runCatching { com.aura.aura_ui.voice.AbuseReactionSounds.hydrate(this) }
        runCatching { com.aura.aura_ui.voice.NaughtySoundSlots.hydrate(this) }
        runCatching { com.aura.aura_ui.gaming.FfMode.hydrate(this) }
        // v18: assistant name before first frame, so the wordmark/greeting
        // never flash "Sora" on a renamed install.
        runCatching { com.aura.aura_ui.personal.AssistantIdentity.hydrate(this) }
        // Before anything starts: the last kill switch / block / version verdict, from disk, so a
        // blocked install stays blocked from its first instant (see GateEnforcer).
        runCatching { RemoteGateManager.hydrate(this) }
        val appScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        runCatching { com.aura.aura_ui.remote.GateEnforcer.watch(this, appScope) }
        // Hydrated at process start rather than lazily in composition: the audio
        // players / MCP bridges read these statically, and a service-started
        // process (boot, quick-settings tile) never runs a Compose screen.
        // On IO, not the main thread: each hydrate first-opens a
        // SharedPreferences file (disk read + XML parse) and neither value is
        // read before the first frame — voice playback and MCP tool calls
        // happen seconds later, long after this lands. (Diagnostics + remote
        // gate above stay synchronous: the gate verdict must exist before
        // anything else starts.)
        appScope.launch {
            runCatching { RecordableVoiceStore.hydrate(this@AuraApplication) }
            runCatching { com.aura.aura_ui.data.preferences.ReadScreenImageStore.hydrate(this@AuraApplication) }
        }
        // v19 Background Jobs: reconcile WorkManager with the saved jobs once
        // per process start (enabled jobs re-scheduled, paused ones
        // cancelled), so a job the user created survives reboots and app
        // updates. On IO: it reads the job store from disk. Nothing new is
        // created here — with no saved jobs this is a no-op.
        appScope.launch {
            runCatching {
                com.aura.aura_ui.backgroundjobs.BackgroundJobScheduler
                    .syncAll(this@AuraApplication)
            }
        }
        // Remote SMS module: owner commands / forwarding / auto-reply. Guarded like
        // every other launch init — an SMS-module failure must never crash the app.
        // No owner/webhook/token defaults: everything is set from Settings only,
        // forwarding + OTP forwarding stay OFF until the user enables forwarding.
        // Deferred to IO: init first-opens two SharedPreferences files (disk read +
        // XML parse), creates a notification channel, registers a network callback
        // and syncs the Telegram service — none of it is needed for the first frame,
        // and all of it used to block the main thread on every cold start (the lag
        // felt when returning from a system permission screen after the OEM had
        // killed the process). Safe to defer: the SMS pipeline and receivers call
        // SmsConfig/SmsStore init themselves, and RemoteSmsManager.init is
        // idempotent, so whichever path runs first wins.
        appScope.launch {
            // Staggered behind the first frame: every consumer (SMS pipeline,
            // receivers, Remote SMS settings, Telegram service) inits
            // SmsConfig itself, and init is idempotent — so this only needs
            // to happen soon, not in the same IO burst as the hydrates and
            // gate refresh above.
            kotlinx.coroutines.delay(1_200L)
            runCatching { com.aura.aura_ui.sms.RemoteSmsManager.init(this@AuraApplication) }
        }
        // After a swipe from recents (ColorOS kills the whole process), Android restarts our sticky
        // services one at a time ~20 s apart, with backoff — the wake word was measured coming back
        // after 81–480 s. Whichever component brings the process back up restarts it.
        // Deferred ~2.5 s and read off the main thread, though: firing
        // startForegroundService from Application.onCreate queued the wake
        // service's onCreate (notification channel + startForeground +
        // ListeningModeController) on the main thread ahead of the first
        // frame whenever the process restarted — e.g. returning from a
        // system permission screen. 2.5 s is still ~30x faster than the
        // sticky-restart path this replaces, and start() is guarded if the
        // FGS start is refused from whatever state we're in by then.
        appScope.launch {
            kotlinx.coroutines.delay(2_500L)
            runCatching {
                if (runCatching {
                        getSharedPreferences("aura_settings", MODE_PRIVATE)
                            .getBoolean("wake_word_enabled", false)
                    }.getOrDefault(false)
                ) {
                    com.aura.aura_ui.services.WakeWordListeningService.start(this@AuraApplication)
                }
            }
        }
        // First remote-gate fetch + launch report, deferred ~4 s past process
        // start: both are network/IO bursts (Remote Config fetch + blocklist,
        // anonymous sign-in + registry write) that used to fire in the same
        // instant as the hydrates above, competing with the first frame.
        // Safe to defer: the gate verdict is already hydrated from disk
        // above (a blocked install stays blocked from its first instant),
        // and the foreground service keeps the gate fresh on a 15-min
        // ticker. Staggered 0.5 s apart so the two bursts don't land
        // together. refresh()/reportLaunch() never throw.
        appScope.launch {
            kotlinx.coroutines.delay(4_000L)
            runCatching { remoteGateManager.refresh() }
        }
        appScope.launch {
            kotlinx.coroutines.delay(4_500L)
            runCatching { deviceRegistry.reportLaunch() }
        }
        // Firebase's own anonymous per-install ID, attached as a custom key so it's
        // easy to eyeball alongside Analytics data. No new identifier is invented —
        // it resets on uninstall and is already attached to every crash report.
        // Off the main thread: first FirebaseInstallations/Crashlytics touch can
        // initialise SDK internals; a diagnostics custom key is never worth
        // delaying the first frame for.
        appScope.launch {
            // Diagnostics only; can wait until startup is well over.
            kotlinx.coroutines.delay(6_000L)
            // Only when the user left diagnostics on.
            if (!runCatching {
                    com.aura.aura_ui.data.preferences.DiagnosticsStore
                        .isEnabled(this@AuraApplication)
                }.getOrDefault(false)
            ) {
                return@launch
            }
            runCatching {
                FirebaseInstallations.getInstance().id.addOnSuccessListener { id ->
                    runCatching {
                        FirebaseCrashlytics.getInstance().setCustomKey("installation_id", id)
                    }
                }
            }
        }
    }

    companion object {
        lateinit var instance: AuraApplication
            private set
    }
}
