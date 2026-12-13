package com.aura.aura_ui.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.ModelDownloadListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.aura.aura_ui.data.preferences.VoicePreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Snapshot of the speech-recognition engine that will hear the next voice turn. */
data class SttEngineInfo(
    val engine: SttEngine,
    /** BCP-47 tag actually requested ("hi-IN" for Hindi/Hinglish), null = device default. */
    val languageTag: String?,
    /** True/false once the platform answered for the on-device pack; null = not checked / not checkable. */
    val onDeviceLanguageReady: Boolean? = null,
) {
    val label: String get() = SttEnginePolicy.label(engine, languageTag)
    val privacyNote: String get() = SttEnginePolicy.privacyNote(engine)
}

/**
 * Live, honest answer to "which engine is listening, and does my voice leave
 * the phone?" for Settings → Voice and any status surface.
 *
 * - [state] is updated by `VoiceCaptureController` on every capture (the engine
 *   that really ran) and by [probe] when a settings screen opens.
 * - The Hindi on-device language pack is Android's to manage: [checkLanguageSupport]
 *   only *asks* (API 33+ `checkRecognitionSupport`), and
 *   [requestLanguageModelDownload] is the platform download flow
 *   (`triggerModelDownload`) — call it ONLY from an explicit user tap, never
 *   automatically; a language pack is a large download and forcing it would
 *   burn the user's data without consent.
 */
object SttEngineStatus {

    private const val TAG = "SttEngineStatus"

    private val _state = MutableStateFlow<SttEngineInfo?>(null)
    val state: StateFlow<SttEngineInfo?> = _state.asStateFlow()

    /** Record the engine a capture actually used (called by the capture path). */
    fun publish(engine: SttEngine, languageTag: String?) {
        val prev = _state.value
        _state.value = SttEngineInfo(
            engine = engine,
            languageTag = languageTag,
            // Keep a known pack answer only if it was about the same language.
            onDeviceLanguageReady = prev?.takeIf { it.languageTag == languageTag }
                ?.onDeviceLanguageReady,
        )
    }

    /**
     * Which engine *would* run now, without opening the mic. Safe to call from
     * Settings on open; also refreshes [state].
     */
    fun probe(context: Context): SttEngineInfo {
        val app = context.applicationContext
        val languageTag = VoicePreferences.sttLanguageTag(app)
        val engine = SttEnginePolicy.select(
            sdkInt = Build.VERSION.SDK_INT,
            onDeviceAvailable = Build.VERSION.SDK_INT >= SttEnginePolicy.ON_DEVICE_MIN_SDK &&
                runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }
                    .getOrDefault(false),
            recognitionAvailable = runCatching { SpeechRecognizer.isRecognitionAvailable(app) }
                .getOrDefault(false),
        )
        val info = SttEngineInfo(engine, languageTag, _state.value
            ?.takeIf { it.languageTag == languageTag }?.onDeviceLanguageReady)
        _state.value = info
        return info
    }

    /**
     * Ask Android (API 33+) whether the chosen language's on-device pack is
     * installed, downloadable, or unsupported. [onResult] gets true = ready to
     * recognise offline now, false = pack missing/unsupported, null = this
     * Android version cannot answer. Main-thread callbacks; recognizer is
     * created and destroyed here, the mic never opens.
     */
    @SuppressLint("NewApi") // guarded by MODEL_SUPPORT_MIN_SDK above
    fun checkLanguageSupport(context: Context, onResult: (Boolean?) -> Unit) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT < SttEnginePolicy.MODEL_SUPPORT_MIN_SDK ||
            !runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false)
        ) {
            onResult(null)
            return
        }
        val languageTag = VoicePreferences.sttLanguageTag(app)
        val recognizer = runCatching {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
        }.getOrElse {
            Log.w(TAG, "on-device recognizer unavailable for support check: ${it.message}")
            onResult(null)
            return
        }
        runCatching {
            recognizer.checkRecognitionSupport(
                recognizerIntent(languageTag),
                app.mainExecutor,
                object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        val ready = languageTag == null ||
                            support.installedOnDeviceLanguages.any {
                                it.toLanguageTag().equals(languageTag, ignoreCase = true)
                            }
                        _state.value = SttEngineInfo(
                            engine = _state.value?.engine ?: SttEngine.ON_DEVICE,
                            languageTag = languageTag,
                            onDeviceLanguageReady = ready,
                        )
                        recognizer.destroy()
                        onResult(ready)
                    }

                    override fun onError(error: Int) {
                        Log.w(TAG, "checkRecognitionSupport error $error")
                        recognizer.destroy()
                        onResult(null)
                    }
                },
            )
        }.onFailure {
            Log.w(TAG, "checkRecognitionSupport failed: ${it.message}")
            runCatching { recognizer.destroy() }
            onResult(null)
        }
    }

    /**
     * Start Android's own language-pack download for the chosen language
     * (API 33+). USER-INITIATED ONLY — wire this to an explicit "Download Hindi
     * voice pack" tap in Settings; never call it on capture or app start.
     * [onResult]: true = pack installed, false = download failed/unsupported
     * on this Android version.
     */
    @SuppressLint("NewApi") // guarded by MODEL_SUPPORT_MIN_SDK above
    fun requestLanguageModelDownload(context: Context, onResult: (Boolean) -> Unit) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT < SttEnginePolicy.MODEL_SUPPORT_MIN_SDK ||
            !runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false)
        ) {
            onResult(false)
            return
        }
        val languageTag = VoicePreferences.sttLanguageTag(app)
        val recognizer = runCatching {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
        }.getOrElse { onResult(false); return }
        runCatching {
            recognizer.triggerModelDownload(
                recognizerIntent(languageTag),
                app.mainExecutor,
                object : ModelDownloadListener {
                    override fun onProgress(completedPercent: Int) {}
                    override fun onSuccess() {
                        _state.value = SttEngineInfo(
                            engine = SttEngine.ON_DEVICE,
                            languageTag = languageTag,
                            onDeviceLanguageReady = true,
                        )
                        recognizer.destroy()
                        onResult(true)
                    }

                    override fun onScheduled() {}
                    override fun onError(error: Int) {
                        Log.w(TAG, "triggerModelDownload error $error")
                        recognizer.destroy()
                        onResult(false)
                    }
                },
            )
        }.onFailure {
            Log.w(TAG, "triggerModelDownload failed: ${it.message}")
            runCatching { recognizer.destroy() }
            onResult(false)
        }
    }

    private fun recognizerIntent(languageTag: String?): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            languageTag?.let {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, it)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, it)
            }
        }
}
