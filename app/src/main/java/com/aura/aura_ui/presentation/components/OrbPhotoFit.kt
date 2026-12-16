package com.aura.aura_ui.presentation.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

// ============================================================================
// ORB PHOTO AUTO-FIT (v36) — a photo put in the Orb adjusts itself:
// ML Kit face detection (on-device, bundled model) + subject bounds from
// the background-removal alpha find the person, then the photo is scaled
// and centred into a square with smart padding so the WHOLE subject fits
// inside the circle — head never cut. No face and no cutout subject =
// whole photo letterboxed inside the square, still fully visible.
// Manual zoom/pan in the preview can still override afterwards.
// ============================================================================

data class OrbPhotoFitResult(
    val bitmap: Bitmap,
    val faceFound: Boolean,
    val subjectFound: Boolean,
)

object OrbPhotoFit {

    const val OUTPUT_PX = 1024

    /** Fraction of the square the subject's longest side may occupy. */
    const val SUBJECT_FRACTION = 0.88f

    /**
     * Compose [source] into a square where the subject fully fits.
     * Call on a background thread (face detection blocks briefly).
     */
    fun autoFit(source: Bitmap, outputPx: Int = OUTPUT_PX): OrbPhotoFitResult {
        val face = detectFace(source)
        val alphaBounds = alphaSubjectBounds(source)
        val subject = subjectBounds(source, face, alphaBounds)
        val fitted = compose(source, subject, outputPx)
        return OrbPhotoFitResult(
            bitmap = fitted,
            faceFound = face != null,
            subjectFound = subject != null,
        )
    }

    /** Largest face box in source pixels, or null (never throws). */
    fun detectFace(source: Bitmap): RectF? = runCatching {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setMinFaceSize(0.08f)
            .build()
        val detector = FaceDetection.getClient(options)
        try {
            val faces = Tasks.await(
                detector.process(InputImage.fromBitmap(source, 0)),
                8, TimeUnit.SECONDS,
            )
            faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                ?.boundingBox?.let { RectF(it) }
        } finally {
            detector.close()
        }
    }.getOrNull()

    /**
     * Subject bounds from transparency (after background removal).
     * Null when the image is effectively opaque edge-to-edge.
     */
    fun alphaSubjectBounds(source: Bitmap): RectF? {
        if (!source.hasAlpha()) return null
        val w = source.width
        val h = source.height
        val step = max(1, max(w, h) / 400)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        val row = IntArray(w)
        var y = 0
        while (y < h) {
            source.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val alpha = (row[x] ushr 24) and 0xFF
                if (alpha > 24) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += step
            }
            y += step
        }
        if (maxX < 0) return null
        val bounds = RectF(
            minX.toFloat(), minY.toFloat(),
            (maxX + 1).toFloat(), (maxY + 1).toFloat(),
        )
        // Opaque edge-to-edge = no cutout subject to speak of.
        if (bounds.width() > w * 0.97f && bounds.height() > h * 0.97f) {
            return null
        }
        return bounds
    }

    /**
     * The subject rectangle to fit: cutout bounds when present (true
     * subject), else the face expanded to head + shoulders + torso.
     * Face also guarantees headroom above the head.
     */
    internal fun subjectBounds(
        source: Bitmap,
        face: RectF?,
        alphaBounds: RectF?,
    ): RectF? {
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val fromFace = face?.let { expandFace(it, w, h) }
        val subject = when {
            alphaBounds != null && fromFace != null -> RectF(
                min(alphaBounds.left, fromFace.left),
                min(alphaBounds.top, face.top - face.height() * 0.35f),
                max(alphaBounds.right, fromFace.right),
                alphaBounds.bottom,
            )
            alphaBounds != null -> RectF(alphaBounds)
            else -> fromFace
        } ?: return null
        subject.left = subject.left.coerceIn(0f, w)
        subject.top = subject.top.coerceIn(0f, h)
        subject.right = subject.right.coerceIn(subject.left + 1f, w)
        subject.bottom = subject.bottom.coerceIn(subject.top + 1f, h)
        return subject
    }

    /** Face box → head, hair, shoulders and upper body. Pure, tested. */
    internal fun expandFace(face: RectF, imageW: Float, imageH: Float): RectF {
        val cx = face.centerX()
        val halfW = face.width() * 1.05f
        return RectF(
            (cx - halfW).coerceAtLeast(0f),
            (face.top - face.height() * 0.60f).coerceAtLeast(0f),
            (cx + halfW).coerceAtMost(imageW),
            (face.bottom + face.height() * 2.6f).coerceAtMost(imageH),
        )
    }

    /**
     * Scale/centre transform: subject's longest side becomes
     * [SUBJECT_FRACTION] of the square, centred horizontally, vertical
     * centre a touch below middle so the head keeps clear headroom.
     * Pure math (unit-tested): returns (scale, translateX, translateY)
     * mapping source pixels to output pixels.
     */
    internal fun fitTransform(
        subject: RectF,
        outputPx: Int,
    ): Triple<Float, Float, Float> {
        val longest = max(subject.width(), subject.height()).coerceAtLeast(1f)
        val scale = outputPx * SUBJECT_FRACTION / longest
        val tx = outputPx / 2f - subject.centerX() * scale
        val ty = outputPx * 0.52f - subject.centerY() * scale
        return Triple(scale, tx, ty)
    }

    private fun compose(
        source: Bitmap,
        subject: RectF?,
        outputPx: Int,
    ): Bitmap {
        val out = Bitmap.createBitmap(outputPx, outputPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val (scale, tx, ty) = if (subject != null) {
            fitTransform(subject, outputPx)
        } else {
            // No subject found: whole photo inside the square, 4% padding.
            val whole = RectF(
                0f, 0f, source.width.toFloat(), source.height.toFloat(),
            )
            val longest = max(whole.width(), whole.height()).coerceAtLeast(1f)
            val s = outputPx * 0.96f / longest
            Triple(
                s,
                outputPx / 2f - whole.centerX() * s,
                outputPx / 2f - whole.centerY() * s,
            )
        }
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate(tx, ty)
        }
        canvas.drawBitmap(source, matrix, paint)
        return out
    }
}
