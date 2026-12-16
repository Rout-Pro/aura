package com.aura.aura_ui.presentation.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

// ============================================================================
// REACTION MEDIA (v29) — Gyan's own photos/videos inside the Orb.
//
// He rejected the 2D Canvas characters and wants the actual media he
// referenced. Pinterest/Instagram artwork is never downloaded or copied
// into the app (public repo); instead he assigns HIS files from his
// phone here. Assigned media takes priority over the Canvas reaction in
// both Home and Chat Orbs for the ~7s reaction window; unassigned
// reactions keep the Canvas fallback.
//
// Photo: copied into app storage at full quality, background removed
// on-device with an edge flood-fill cutout (best on solid/plain
// backgrounds — the common case for reaction stills; busy backgrounds
// keep more of the photo, labelled honestly in the hub), then shown
// STATIC: no bob, tilt, wiggle or blink overlays ("photo na hile").
// Video: copied, played muted + looping inside the circular Orb,
// paused when the reaction ends or the app backgrounds.
// ============================================================================

enum class ReactionMediaType { PHOTO, VIDEO }

data class ReactionMediaAssignment(
    val kind: ReactionKind,
    val type: ReactionMediaType,
    val path: String,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val fill: Boolean = true,
    val audio: Boolean = false,
    val bgRemoved: Boolean = false,
)

object ReactionMediaStore {
    private const val PREFS = "iris_reaction_media"
    private const val KEY = "assignments"
    const val MAX_PHOTO_BYTES = 25L * 1024 * 1024
    const val MAX_VIDEO_BYTES = 120L * 1024 * 1024

    fun dir(context: Context): File =
        File(context.filesDir, "reaction_media").apply { mkdirs() }

    fun all(context: Context): Map<ReactionKind, ReactionMediaAssignment> =
        runCatching {
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, null) ?: return emptyMap()
            val obj = JSONObject(raw)
            val out = mutableMapOf<ReactionKind, ReactionMediaAssignment>()
            for (name in obj.keys()) {
                val kind = runCatching { ReactionKind.valueOf(name) }.getOrNull() ?: continue
                val o = obj.optJSONObject(name) ?: continue
                val path = o.optString("path")
                if (path.isBlank() || !File(path).exists()) continue
                out[kind] = ReactionMediaAssignment(
                    kind = kind,
                    type = runCatching {
                        ReactionMediaType.valueOf(o.optString("type"))
                    }.getOrDefault(ReactionMediaType.PHOTO),
                    path = path,
                    zoom = o.optDouble("zoom", 1.0).toFloat().coerceIn(0.5f, 3f),
                    panX = o.optDouble("panX", 0.0).toFloat().coerceIn(-1f, 1f),
                    panY = o.optDouble("panY", 0.0).toFloat().coerceIn(-1f, 1f),
                    fill = o.optBoolean("fill", true),
                    audio = o.optBoolean("audio", false),
                    bgRemoved = o.optBoolean("bgRemoved", false),
                )
            }
            out
        }.getOrDefault(emptyMap())

    fun get(context: Context, kind: ReactionKind): ReactionMediaAssignment? =
        if (kind == ReactionKind.NONE) null else all(context)[kind]

    fun save(context: Context, assignment: ReactionMediaAssignment) {
        val next = all(context).toMutableMap()
        next[assignment.kind]?.let { old ->
            if (old.path != assignment.path) runCatching { File(old.path).delete() }
        }
        next[assignment.kind] = assignment
        persist(context, next)
    }

    fun remove(context: Context, kind: ReactionKind) {
        val next = all(context).toMutableMap()
        next.remove(kind)?.let { runCatching { File(it.path).delete() } }
        persist(context, next)
    }

    private fun persist(
        context: Context,
        map: Map<ReactionKind, ReactionMediaAssignment>,
    ) {
        val obj = JSONObject()
        for ((kind, a) in map) {
            obj.put(
                kind.name,
                JSONObject()
                    .put("type", a.type.name).put("path", a.path)
                    .put("zoom", a.zoom.toDouble())
                    .put("panX", a.panX.toDouble()).put("panY", a.panY.toDouble())
                    .put("fill", a.fill).put("audio", a.audio)
                    .put("bgRemoved", a.bgRemoved),
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, obj.toString()).apply()
    }

    /**
     * Copy a picked photo/video into app storage. Returns the assignment
     * or an error message. Photo background removal runs here (IO).
     */
    suspend fun import(
        context: Context,
        kind: ReactionKind,
        uri: Uri,
        removeBackground: Boolean,
    ): Result<ReactionMediaAssignment> = withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val isVideo = mime.startsWith("video/")
            val isPhoto = mime.startsWith("image/")
            require(isVideo || isPhoto) { "Ye file photo ya video nahi hai." }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("File padhi nahi gayi.")
            val limit = if (isVideo) MAX_VIDEO_BYTES else MAX_PHOTO_BYTES
            require(bytes.size <= limit) {
                if (isVideo) "Video bahut badi hai (120 MB se zyada)." else "Photo bahut badi hai (25 MB se zyada)."
            }
            if (isVideo) {
                val ext = when {
                    mime.contains("mp4") -> "mp4"
                    mime.contains("webm") -> "webm"
                    mime.contains("3gpp") -> "3gp"
                    else -> "mp4"
                }
                val out = File(dir(context), "${kind.name.lowercase()}.$ext")
                out.writeBytes(bytes)
                val a = ReactionMediaAssignment(kind, ReactionMediaType.VIDEO, out.absolutePath)
                save(context, a)
                a
            } else {
                val prepared = preparePhotoBytes(bytes, removeBackground)
                savePreparedPhoto(context, kind, prepared, 1f, 0f, 0f)
            }
        }
    }

    /** A photo processed for the Orb but not saved yet (preview first). */
    data class PreparedPhoto(
        val bitmap: Bitmap,
        val bgRemoved: Boolean,
        val faceFound: Boolean,
        val subjectFound: Boolean,
    )

    /**
     * Decode + background removal + v36 auto-fit (face/subject detection,
     * scaled and centred so the whole subject fits inside the circle,
     * head never cut). Nothing is saved — the preview dialog decides.
     */
    suspend fun preparePhoto(
        context: Context,
        uri: Uri,
        removeBackground: Boolean,
    ): Result<PreparedPhoto> = withContext(Dispatchers.IO) {
        runCatching {
            val mime = context.contentResolver.getType(uri).orEmpty()
            require(mime.startsWith("image/")) { "Ye file photo nahi hai." }
            val bytes = context.contentResolver.openInputStream(uri)
                ?.use { it.readBytes() } ?: error("File padhi nahi gayi.")
            require(bytes.size <= MAX_PHOTO_BYTES) {
                "Photo bahut badi hai (25 MB se zyada)."
            }
            preparePhotoBytes(bytes, removeBackground)
        }
    }

    private fun preparePhotoBytes(
        bytes: ByteArray,
        removeBackground: Boolean,
    ): PreparedPhoto {
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: error("Photo khul nahi payi — doosri photo try karo.")
        // Keep quality: only cap extreme sizes at 1600px (Orb shows far
        // smaller; original bytes beyond that add no quality).
        val scaled = scaleDown(decoded, 1600)
        val cutout = if (removeBackground) {
            removeBackgroundFloodFill(scaled)
        } else {
            null
        }
        val fit = OrbPhotoFit.autoFit(cutout ?: scaled)
        return PreparedPhoto(
            bitmap = fit.bitmap,
            bgRemoved = cutout != null,
            faceFound = fit.faceFound,
            subjectFound = fit.subjectFound,
        )
    }

    /** Save a previewed photo with the user's manual zoom/pan on top. */
    suspend fun savePreparedPhoto(
        context: Context,
        kind: ReactionKind,
        prepared: PreparedPhoto,
        zoom: Float,
        panX: Float,
        panY: Float,
    ): ReactionMediaAssignment = withContext(Dispatchers.IO) {
        val out = File(dir(context), "${kind.name.lowercase()}.png")
        out.outputStream().use {
            prepared.bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val a = ReactionMediaAssignment(
            kind, ReactionMediaType.PHOTO, out.absolutePath,
            zoom = zoom.coerceIn(0.5f, 3f),
            panX = panX.coerceIn(-1f, 1f),
            panY = panY.coerceIn(-1f, 1f),
            // Auto-fitted square: Fit shows the whole subject inside the
            // circle; Fill would crop the head again.
            fill = false,
            bgRemoved = prepared.bgRemoved,
        )
        save(context, a)
        a
    }

    private fun scaleDown(bitmap: Bitmap, maxPx: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxPx) return bitmap
        val scale = maxPx.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }
}

/**
 * On-device background removal: flood fill from the image edges through
 * pixels similar to the border colour, making them transparent, with a
 * soft edge. Works fully on solid/plain backgrounds (most reaction
 * stills); on busy backgrounds it removes what it safely can and keeps
 * the subject. Returns null when almost nothing / almost everything
 * would be removed (keeps the original instead of ruining it).
 */
internal fun removeBackgroundFloodFill(source: Bitmap): Bitmap? {
    val w = source.width
    val h = source.height
    if (w < 8 || h < 8) return null
    val pixels = IntArray(w * h)
    source.getPixels(pixels, 0, w, 0, 0, w, h)
    // Border colour = average of the four corners' neighbourhoods.
    fun avg(cx: Int, cy: Int): IntArray {
        var r = 0; var g = 0; var b = 0; var n = 0
        for (dy in -2..2) for (dx in -2..2) {
            val x = (cx + dx).coerceIn(0, w - 1)
            val y = (cy + dy).coerceIn(0, h - 1)
            val p = pixels[y * w + x]
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF; n++
        }
        return intArrayOf(r / n, g / n, b / n)
    }
    val corners = listOf(avg(2, 2), avg(w - 3, 2), avg(2, h - 3), avg(w - 3, h - 3))
    val bg = IntArray(3) { i -> corners.sumOf { it[i] } / corners.size }
    val tolerance = 42
    fun similar(p: Int): Boolean {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        return abs(r - bg[0]) + abs(g - bg[1]) + abs(b - bg[2]) < tolerance * 2
    }
    val removed = BooleanArray(w * h)
    val stack = ArrayDeque<Int>()
    fun push(i: Int) {
        if (!removed[i] && similar(pixels[i])) {
            removed[i] = true
            stack.addLast(i)
        }
    }
    for (x in 0 until w) { push(x); push((h - 1) * w + x) }
    for (y in 0 until h) { push(y * w); push(y * w + w - 1) }
    while (stack.isNotEmpty()) {
        val i = stack.removeLast()
        val x = i % w
        val y = i / w
        if (x > 0) push(i - 1)
        if (x < w - 1) push(i + 1)
        if (y > 0) push(i - w)
        if (y < h - 1) push(i + w)
    }
    val removedCount = removed.count { it }
    val fraction = removedCount.toFloat() / (w * h)
    if (fraction < 0.04f || fraction > 0.92f) return null
    val out = pixels.copyOf()
    for (i in out.indices) {
        if (removed[i]) {
            out[i] = 0
        } else {
            // Feather: semi-transparent where a kept pixel touches removed.
            val x = i % w
            val y = i / w
            val edge = (x > 0 && removed[i - 1]) || (x < w - 1 && removed[i + 1]) ||
                (y > 0 && removed[i - w]) || (y < h - 1 && removed[i + w])
            if (edge) {
                val a = ((out[i] ushr 24) and 0xFF) * 3 / 4
                out[i] = (a shl 24) or (out[i] and 0x00FFFFFF)
            }
        }
    }
    return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
}

/**
 * Assigned reaction media inside the circular Orb. Photo is STATIC
 * (no bob/tilt/wiggle). Video loops muted (unless audio enabled),
 * clipped to the circle, paused on background, released on dispose.
 * Returns false via [onUnavailable] handling by caller when no media.
 */
@Composable
fun ReactionMediaView(
    assignment: ReactionMediaAssignment,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(
        modifier = modifier.size(size).clip(CircleShape)
            .background(Color(0xFF10131E)),
    ) {
        when (assignment.type) {
            ReactionMediaType.PHOTO -> {
                var bitmap by remember(assignment.path) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(assignment.path) {
                    bitmap = withContext(Dispatchers.IO) {
                        runCatching { BitmapFactory.decodeFile(assignment.path) }.getOrNull()
                    }
                }
                bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = if (assignment.fill) {
                            ContentScale.Crop
                        } else {
                            ContentScale.Fit
                        },
                        modifier = Modifier.size(size).graphicsLayer {
                            scaleX = assignment.zoom
                            scaleY = assignment.zoom
                            translationX = assignment.panX * size.toPx() * 0.35f
                            translationY = assignment.panY * size.toPx() * 0.35f
                        },
                    )
                }
            }
            ReactionMediaType.VIDEO -> {
                ReactionVideoView(assignment = assignment, size = size)
            }
        }
    }
}

@Composable
private fun ReactionVideoView(assignment: ReactionMediaAssignment, size: Dp) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var player by remember(assignment.path) { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(assignment.path) {
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }
    DisposableEffect(lifecycleOwner, assignment.path) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runCatching { player?.pause() }
                Lifecycle.Event.ON_RESUME -> runCatching { player?.start() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(
                        surface: SurfaceTexture, width: Int, height: Int,
                    ) {
                        runCatching {
                            val mp = MediaPlayer()
                            mp.setDataSource(assignment.path)
                            mp.setSurface(android.view.Surface(surface))
                            mp.isLooping = true
                            if (!assignment.audio) mp.setVolume(0f, 0f)
                            mp.setOnPreparedListener { it.start() }
                            mp.setOnErrorListener { _, _, _ -> true }
                            mp.prepareAsync()
                            player = mp
                        }
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: SurfaceTexture, width: Int, height: Int,
                    ) = Unit

                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        runCatching { player?.release() }
                        player = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                }
            }
        },
        modifier = Modifier.size(size).graphicsLayer {
            scaleX = assignment.zoom
            scaleY = assignment.zoom
            translationX = assignment.panX * size.toPx() * 0.35f
            translationY = assignment.panY * size.toPx() * 0.35f
        },
    )
}
