package com.aura.aura_ui.guided

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.aura.aura_ui.accessibility.AuraAccessibilityService

/**
 * The "ghaira" (ring) for Show-me-how (v19, Team J): a pulsing rounded ring +
 * arrow + short label drawn AROUND the control the user should tap. The window
 * is NOT_TOUCHABLE + NOT_FOCUSABLE, so it can never intercept the tap it is
 * pointing at — control stays entirely with the user. It removes itself after
 * [SHOW_MS]; [dismiss] removes it sooner (topic done, screen changed, …).
 *
 * Window type, in order of preference:
 *  1. TYPE_ACCESSIBILITY_OVERLAY via the running accessibility service — no
 *     extra permission, and the service is already the user's consent for
 *     Iris to see/annotate the screen;
 *  2. TYPE_APPLICATION_OVERLAY when the user has granted "Display over other
 *     apps";
 *  3. neither → [show] returns false and the caller explains + offers the
 *     permission page. The permission is never requested silently.
 */
object GuidedOverlay {

    private const val TAG = "GuidedOverlay"
    const val SHOW_MS = 9_000L

    private val handler = Handler(Looper.getMainLooper())
    private var current: Pair<WindowManager, View>? = null
    private var dismissRunnable: Runnable? = null

    /** True when a ring can be drawn right now (either window route). */
    fun canShow(context: Context): Boolean =
        AuraAccessibilityService.instance != null || Settings.canDrawOverlays(context)

    /**
     * Ring [bounds] (screen pixels) with [label] beside it. Returns false when
     * no overlay route is available — the caller must say so honestly instead
     * of pretending a ring appeared.
     */
    fun show(context: Context, bounds: Rect, label: String): Boolean {
        val service = AuraAccessibilityService.instance
        val (windowContext, type) = when {
            service != null -> service to WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            Settings.canDrawOverlays(context) ->
                context.applicationContext to WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else -> return false
        }
        val wm = windowContext.getSystemService(WindowManager::class.java) ?: return false
        // Synchronous on the main thread so the return value is the truth
        // (addView really succeeded); posted otherwise, best-effort.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return addRing(wm, windowContext, type, bounds, label)
        }
        handler.post { addRing(wm, windowContext, type, bounds, label) }
        return true
    }

    private fun addRing(
        wm: WindowManager,
        windowContext: Context,
        type: Int,
        bounds: Rect,
        label: String,
    ): Boolean {
        dismissNow()
        val view = RingView(windowContext, Rect(bounds), label)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        val added = runCatching { wm.addView(view, params) }
            .onFailure { Log.w(TAG, "ring add failed: ${it.message}") }
            .isSuccess
        if (added) {
            current = wm to view
            val r = Runnable { dismissNow() }
            dismissRunnable = r
            handler.postDelayed(r, SHOW_MS)
        }
        return added
    }

    fun dismiss() {
        handler.post { dismissNow() }
    }

    private fun dismissNow() {
        dismissRunnable?.let { handler.removeCallbacks(it) }
        dismissRunnable = null
        current?.let { (wm, view) -> runCatching { wm.removeView(view) } }
        current = null
    }

    /** Ring + arrow + label chip, pure Canvas (no Compose, no theme coupling). */
    private class RingView(
        context: Context,
        private val target: Rect,
        private val label: String,
    ) : View(context) {

        private val density = resources.displayMetrics.density
        private var pulse = 0f
        private val animator = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900L
            repeatCount = android.animation.ValueAnimator.INFINITE
            repeatMode = android.animation.ValueAnimator.REVERSE
            addUpdateListener {
                pulse = it.animatedValue as Float
                invalidate()
            }
        }

        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(0, 200, 120)
        }
        private val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(235, 10, 60, 40)
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 15f * density
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        init {
            background = null
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            animator.start()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val pad = (10f + 4f * pulse) * density
            val ring = RectF(
                target.left - pad, target.top - pad,
                target.right + pad, target.bottom + pad,
            )
            ringPaint.strokeWidth = (3.5f + 1.5f * pulse) * density
            val corner = 18f * density
            canvas.drawRoundRect(ring, corner, corner, ringPaint)

            // Label chip: below the ring when there is room, above otherwise.
            val text = label
            val textWidth = textPaint.measureText(text)
            val chipPadX = 14f * density
            val chipH = 38f * density
            val chipW = textWidth + chipPadX * 2
            val screenW = width.toFloat()
            val chipLeft = (ring.centerX() - chipW / 2).coerceIn(8f * density, maxOf(8f * density, screenW - chipW - 8f * density))
            val below = ring.bottom + 18f * density
            val chipTop = if (below + chipH < height) below else ring.top - chipH - 18f * density
            val chip = RectF(chipLeft, chipTop, chipLeft + chipW, chipTop + chipH)
            canvas.drawRoundRect(chip, chipH / 2, chipH / 2, chipPaint)
            val baseline = chip.centerY() - (textPaint.descent() + textPaint.ascent()) / 2
            canvas.drawText(text, chip.left + chipPadX, baseline, textPaint)

            // Arrow from chip edge to the ring edge it points at.
            val fromY = if (chipTop > ring.bottom) chip.top else chip.bottom
            val toY = if (chipTop > ring.bottom) ring.bottom + 2f * density else ring.top - 2f * density
            val x = ring.centerX().coerceIn(chip.left + 16f * density, chip.right - 16f * density)
            ringPaint.strokeWidth = 3f * density
            canvas.drawLine(x, fromY, x, toY, ringPaint)
            val head = 8f * density
            val dir = if (toY < fromY) -1f else 1f
            canvas.drawLine(x, toY, x - head, toY - dir * head, ringPaint)
            canvas.drawLine(x, toY, x + head, toY - dir * head, ringPaint)
        }
    }
}
