package com.aura.aura_ui.guardian

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ============================================================================
// VOICE SAMPLE RECORDER (Voice Guardian, v18) — records a few seconds of
// 16 kHz mono PCM into MEMORY ONLY for fingerprint extraction. No file is
// written, nothing is uploaded; the caller drops the array after use.
// ============================================================================

sealed interface RecordResult {
    data class Ok(val pcm: FloatArray) : RecordResult {
        override fun equals(other: Any?): Boolean =
            other is Ok && pcm.contentEquals(other.pcm)

        override fun hashCode(): Int = pcm.contentHashCode()
    }

    data object PermissionMissing : RecordResult
    data class Failed(val reason: String) : RecordResult
}

object VoiceSampleRecorder {

    fun hasMicPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Record [seconds] of audio. Blocking reads run on IO; the recorder is
     * always stopped and released, even on failure.
     */
    suspend fun record(context: Context, seconds: Int): RecordResult {
        if (!hasMicPermission(context)) return RecordResult.PermissionMissing
        return withContext(Dispatchers.IO) {
            val sampleRate = VoiceFingerprint.SAMPLE_RATE
            val totalSamples = sampleRate * seconds.coerceIn(1, 10)
            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            if (minBuffer <= 0) return@withContext RecordResult.Failed("microphone unavailable")
            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuffer, totalSamples * 2),
                )
            } catch (e: SecurityException) {
                return@withContext RecordResult.PermissionMissing
            } catch (e: Exception) {
                return@withContext RecordResult.Failed(e.message ?: "recorder init failed")
            }
            try {
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    return@withContext RecordResult.Failed("microphone could not start")
                }
                val shorts = ShortArray(totalSamples)
                var read = 0
                recorder.startRecording()
                while (read < totalSamples) {
                    // Honour cancellation between reads instead of holding
                    // the mic for the full sample after the UI went away.
                    if (!kotlinx.coroutines.currentCoroutineContext()
                            .let { it[kotlinx.coroutines.Job]?.isActive != false }
                    ) {
                        throw kotlinx.coroutines.CancellationException("recording cancelled")
                    }
                    val n = recorder.read(shorts, read, totalSamples - read)
                    if (n <= 0) break
                    read += n
                }
                if (read < sampleRate) {
                    return@withContext RecordResult.Failed("recording too short")
                }
                val pcm = FloatArray(read) { shorts[it] / 32768f }
                RecordResult.Ok(pcm)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                RecordResult.Failed(e.message ?: "recording failed")
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
            }
        }
    }
}
