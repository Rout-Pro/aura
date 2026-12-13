package com.aura.aura_ui.livevision

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import com.aura.aura_ui.agent.conversation.Brain
import com.aura.aura_ui.agent.llm.ModelCatalog
import com.aura.aura_ui.ecosystem.EcosystemAi
import com.aura.aura_ui.utils.AgentLogger
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * The two senses behind Camera Vision (Iris v18):
 *  1. On-device OCR (ML Kit Latin, bundled — no network, no key).
 *  2. The user's own vision-capable brain, when one is configured
 *     (selected provider first, same routing as Creator Studio), called
 *     over the OpenAI-compatible chat endpoint with the photo inline.
 *     The photo goes only to that provider, only for this answer.
 *
 * No vision brain configured ⇒ [visionAnswer] returns
 * [VisionResult.NotConfigured] and the caller says so plainly; a failed
 * call is [VisionResult.Failed], never a dressed-up guess.
 */
object VisionModelClient {

    sealed interface VisionResult {
        data class Answered(val text: String, val providerLabel: String) : VisionResult
        data object NotConfigured : VisionResult
        data class Failed(val reason: String) : VisionResult
    }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    /** True when a configured brain looks vision-capable. */
    fun hasVisionBrain(context: Context): Boolean =
        EcosystemAi.textBrains(context).any { isVisionCapable(it) }

    fun isVisionCapable(brain: Brain): Boolean {
        if (runCatching { ModelCatalog.visionFor(brain.endpoint, brain.modelId, null) }
                .getOrDefault(false)
        ) {
            return true
        }
        // OpenRouter modality lives in its /models payload (not fetched
        // here); a name check keeps well-known vision models usable.
        val id = brain.modelId.lowercase()
        return listOf(
            "vision", "gpt-4o", "gpt-4.1", "gpt-5", "gemini", "claude",
            "llama-4", "scout", "maverick", "qwen2-vl", "qwen2.5-vl", "pixtral",
        ).any { it in id } && "embedding" !in id && "whisper" !in id
    }

    /** On-device OCR lines from [bitmap]; empty on failure, never invented. */
    suspend fun ocrLines(bitmap: Bitmap): List<String> {
        val result = withTimeoutOrNull(6_000L) {
            suspendCancellableCoroutine { cont ->
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(InputImage.fromBitmap(bitmap, 0))
                    .addOnSuccessListener { text ->
                        val lines = text.textBlocks.flatMap { block ->
                            block.lines.map { it.text.trim() }
                        }.filter { it.isNotEmpty() }
                        if (cont.isActive) cont.resume(lines)
                    }
                    .addOnFailureListener { e ->
                        AgentLogger.Screen.w("Camera OCR failed: ${e.message}")
                        if (cont.isActive) cont.resume(emptyList())
                    }
            }
        }
        return result ?: emptyList()
    }

    /**
     * Ask the configured vision brain about [bitmap]. The bitmap is
     * downscaled/JPEG-encoded in memory; nothing is written to disk here.
     */
    suspend fun visionAnswer(
        context: Context,
        bitmap: Bitmap,
        question: String,
    ): VisionResult {
        val brains = EcosystemAi.textBrains(context).filter { isVisionCapable(it) }
        if (brains.isEmpty()) return VisionResult.NotConfigured
        val jpegBase64 = withContext(Dispatchers.Default) {
            val scaled = downscale(bitmap, maxSide = 1024)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            if (scaled !== bitmap) scaled.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
        val prompt = buildString {
            append("Tum Iris ho, user ke phone ki camera photo dekh rahi ho. ")
            append("User ka sawaal: \"").append(question.ifBlank { "Ye kya hai?" }).append("\". ")
            append(
                "Photo mein jo sach mein dikh raha hai, sirf wahi batao — cheez ka " +
                    "naam, rang, aur padhne layak text ho to woh bhi. Jo pakka nahi " +
                    "dikhta, use pakka mat bolo. Jawab chhota rakho (2-4 line), " +
                    "Roman Hinglish mein, jaise bolkar bata rahi ho.",
            )
        }
        var lastFailure = "provider did not answer"
        for (brain in brains) {
            val text = callBrain(brain, prompt, jpegBase64)
            if (!text.isNullOrBlank()) {
                return VisionResult.Answered(
                    text.trim(),
                    "${brain.endpoint.displayName} · ${brain.modelId}",
                )
            }
            lastFailure = "${brain.endpoint.displayName} did not answer"
        }
        return VisionResult.Failed(lastFailure)
    }

    private suspend fun callBrain(brain: Brain, prompt: String, jpegBase64: String): String? =
        withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("model", brain.modelId)
                put(
                    "messages",
                    JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put(
                                "content",
                                JSONArray()
                                    .put(
                                        JSONObject().apply {
                                            put("type", "text")
                                            put("text", prompt)
                                        },
                                    )
                                    .put(
                                        JSONObject().apply {
                                            put("type", "image_url")
                                            put(
                                                "image_url",
                                                JSONObject().apply {
                                                    put(
                                                        "url",
                                                        "data:image/jpeg;base64,$jpegBase64",
                                                    )
                                                },
                                            )
                                        },
                                    ),
                            )
                        },
                    ),
                )
                put("temperature", 0.3)
                if (brain.modelId.lowercase().contains("gemini")) {
                    val thinking =
                        if (com.aura.aura_ui.agent.llm.GeminiThinkingWire
                                .usesThinkingLevel(brain.modelId)
                        ) {
                            JSONObject().put("thinking_level", "low")
                        } else {
                            JSONObject().put("thinking_budget", 0)
                        }
                    put(
                        "extra_body",
                        JSONObject().put(
                            "google",
                            JSONObject().put("thinking_config", thinking),
                        ),
                    )
                }
            }.toString()
            runCatching {
                val builder = Request.Builder()
                    .url(brain.endpoint.baseUrl.trimEnd('/') + brain.endpoint.chatCompletionsPath)
                    .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                if (brain.apiKey.isNotBlank()) {
                    builder.header("Authorization", "Bearer ${brain.apiKey}")
                }
                http.newCall(builder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val why = runCatching { resp.body?.string().orEmpty() }
                            .getOrDefault("").take(300)
                        AgentLogger.Screen.w(
                            "Camera vision HTTP ${resp.code} " +
                                "(${brain.endpoint.id}/${brain.modelId}): $why",
                        )
                        return@use null
                    }
                    JSONObject(resp.body?.string().orEmpty())
                        .optJSONArray("choices")?.optJSONObject(0)
                        ?.optJSONObject("message")?.optString("content")
                        ?.takeIf { it.isNotBlank() }
                }
            }.getOrElse {
                AgentLogger.Screen.w("Camera vision call failed: ${it.message}")
                null
            }
        }

    private fun downscale(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val scale = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }
}
