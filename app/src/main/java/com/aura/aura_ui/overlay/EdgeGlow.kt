package com.aura.aura_ui.overlay

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.accessibility.ScreenGeometry

/**
 * The white rim glow — AURA's one and only edge-lighting effect.
 *
 * This is the glow that shows during automation, promoted to the single implementation.
 * Three used to exist and drift apart:
 *  - `EdgeGlowOverlay` (a second Canvas view with corner radials, driven by the retired
 *    Python backend's `visual_feedback` WebSocket message) — deleted.
 *  - `AuraEdgeGlow` (a Compose copy drawn *inside* the assistant panel, hand-matched
 *    "pixel-for-pixel" to this one) — deleted. It could only ever hug AURA's own window,
 *    which is why it read wrong once that window stopped covering the screen.
 *  - `EdgeGlowCanvasView` (inner class of AuraOverlayService) — this, extracted here.
 *
 * ## It must not affect the screen
 *
 * Three separate mechanisms, each deliberate:
 *
 * 1. **`TYPE_ACCESSIBILITY_OVERLAY` when the accessibility service is bound.** A plain
 *    `TYPE_APPLICATION_OVERLAY` is an *untrusted* overlay: the framework stamps
 *    `FLAG_WINDOW_IS_OBSCURED` on every touch delivered to the app underneath, and any
 *    view using `setFilterTouchesWhenObscured()` silently rejects its own buttons —
 *    "an app is blocking the screen". `FLAG_NOT_TOUCHABLE` does not help; it stops *us*
 *    receiving touches, not the obscured stamp. Accessibility overlays are trusted and
 *    are excluded from that calculation, so a full-screen glow costs the app behind
 *    nothing. Falls back to `TYPE_APPLICATION_OVERLAY` when accessibility is off.
 * 2. **`FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE`** — decoration never takes input.
 * 3. **Excluded from screen capture** (Android 13+) so the glow cannot bleed into
 *    `perceive_screen` screenshots. It is on screen for the whole of a run, which is
 *    exactly when perception is capturing.
 */
/**
 * Window size for the glow in the CURRENT orientation.
 *
 * [ScreenGeometry.realSizePx] reads `maximumWindowMetrics`, whose
 * bounds stay in the display's NATURAL orientation (portrait on a
 * phone) even when the device is rotated. Sizing the overlay window
 * from that alone parked a portrait-width window on the left of a
 * landscape game — the ~40%-wide teal band in the user's Free Fire MAX
 * screenshot (v22). Swap the axes whenever the orientation disagrees
 * with the natural aspect, so the frame always hugs all four edges.
 */
internal fun edgeGlowWindowSize(
    naturalWidthPx: Int,
    naturalHeightPx: Int,
    landscape: Boolean,
): Pair<Int, Int> {
    if (naturalWidthPx <= 0 || naturalHeightPx <= 0) {
        return naturalWidthPx to naturalHeightPx
    }
    val naturalIsLandscape = naturalWidthPx > naturalHeightPx
    return if (landscape != naturalIsLandscape) {
        naturalHeightPx to naturalWidthPx
    } else {
        naturalWidthPx to naturalHeightPx
    }
}

internal class EdgeGlow(private val fallbackContext: Context) {

    private var view: View? = null
    private var windowManager: WindowManager? = null
    private var hostContext: Context? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    /**
     * Rotation while the glow is up (portrait app -> landscape game):
     * resize the window to the new orientation immediately, or the
     * portrait-sized window stays as a vertical band on the left.
     */
    private val configCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            resizeToCurrentOrientation()
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    val isShowing: Boolean get() = view != null

    /**
     * Glow colour for the current agent state (listening green, thinking
     * purple-pink, speaking orange, acting blue, idle white). Remembered
     * across show()/hide() so a glow that attaches mid-session is already
     * the right colour, and animated on change so states cross-fade
     * instead of snapping. User report 2026-12-12: white rim while
     * listening — the glow was hard-coded white.
     */
    @Volatile
    private var stateColor: Int = Color.WHITE

    fun setStateColor(argb: Int) {
        if (stateColor == argb) return
        stateColor = argb
        (view as? GlowView)?.animateColorTo(argb)
    }

    /** Attach the glow. Already showing: re-sync the size and return. */
    @Synchronized
    fun show() {
        if (view != null) {
            resizeToCurrentOrientation()
            return
        }

        // Prefer the accessibility service as the window host — that is what makes the
        // window a trusted overlay. Falls back to the calling service's context.
        val a11y = AuraAccessibilityService.instance
        val host: Context = a11y ?: fallbackContext
        val trusted = a11y != null

        val wm = host.getSystemService(WindowManager::class.java) ?: run {
            Log.w(TAG, "No WindowManager — edge glow skipped")
            return
        }

        val type = when {
            trusted -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else -> @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
        }

        // Real display pixels, not MATCH_PARENT: MATCH_PARENT is relative to the app
        // window area and leaves the status bar / gesture nav uncovered, so the rim
        // would stop short of the physical screen edge. Orientation-aware
        // (edgeGlowWindowSize): maximumWindowMetrics bounds do not rotate.
        val (naturalW, naturalH) = ScreenGeometry.realSizePx(host)
        val landscape = host.resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        val (screenW, screenH) = edgeGlowWindowSize(naturalW, naturalH, landscape)

        val params = WindowManager.LayoutParams(
            screenW, screenH,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0; y = 0
        }

        val glow = GlowView(host, stateColor)
        try {
            wm.addView(glow, params)
            view = glow
            windowManager = wm
            hostContext = host
            layoutParams = params
            runCatching { host.registerComponentCallbacks(configCallbacks) }
            Log.i(TAG, "Edge glow shown (${screenW}x$screenH, trusted=$trusted)")
        } catch (e: Exception) {
            Log.e(TAG, "Error showing edge glow", e)
        }
    }

    /**
     * Resize the live window to the display's current orientation.
     * Called on configuration change and on a repeat [show]; a no-op
     * when hidden or when the size already matches.
     */
    @Synchronized
    private fun resizeToCurrentOrientation() {
        val glow = view ?: return
        val wm = windowManager ?: return
        val host = hostContext ?: return
        val params = layoutParams ?: return
        val (naturalW, naturalH) = ScreenGeometry.realSizePx(host)
        val landscape = host.resources.configuration.orientation ==
            Configuration.ORIENTATION_LANDSCAPE
        val (screenW, screenH) = edgeGlowWindowSize(naturalW, naturalH, landscape)
        if (screenW <= 0 || screenH <= 0) return
        if (params.width == screenW && params.height == screenH) return
        params.width = screenW
        params.height = screenH
        runCatching { wm.updateViewLayout(glow, params) }
            .onSuccess {
                glow.invalidate()
                Log.i(TAG, "Edge glow resized to ${screenW}x$screenH (landscape=$landscape)")
            }
            .onFailure { Log.w(TAG, "Edge glow resize failed: ${it.message}") }
    }

    /** Detach the glow. No-op when not showing. */
    @Synchronized
    fun hide() {
        val glow = view ?: return
        runCatching { hostContext?.unregisterComponentCallbacks(configCallbacks) }
        runCatching { windowManager?.removeView(glow) }
            .onFailure { Log.w(TAG, "Error removing edge glow: ${it.message}") }
        view = null
        windowManager = null
        hostContext = null
        layoutParams = null
        Log.i(TAG, "Edge glow hidden")
    }

    /**
     * Pure-Canvas view that draws white gradient strips at each screen edge.
     * No Compose, no theme, no Material surface — only pixels we paint.
     * A ValueAnimator drives the breathing alpha (0.28 ↔ 0.72, 2.2 s).
     */
    private class GlowView(context: Context, initialColor: Int) : View(context) {

        private var currentColor: Int = initialColor
        private var colorAnimator: ValueAnimator? = null

        fun animateColorTo(target: Int) {
            colorAnimator?.cancel()
            colorAnimator = ValueAnimator.ofObject(ArgbEvaluator(), currentColor, target).apply {
                duration = 350
                addUpdateListener {
                    currentColor = it.animatedValue as Int
                    invalidate()
                }
                start()
            }
        }

        // Breathing alpha, throttled to ~20fps: the 2.2s sine is
        // indistinguishable at 50ms steps, but unthrottled it invalidated
        // this full-screen overlay at panel refresh rate for the whole
        // automation run. onDraw reads the animator's current value, so
        // skipped frames lose nothing. (The 350ms colour cross-fade above
        // stays unthrottled — short-lived, and stepping would show.)
        private var lastBreathInvalidateMs = 0L

        private val animator = ValueAnimator.ofFloat(0.28f, 0.72f).apply {
            duration = 2200
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val now = SystemClock.uptimeMillis()
                if (now - lastBreathInvalidateMs >= 50L) {
                    lastBreathInvalidateMs = now
                    invalidate()
                }
            }
        }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Gradient stop positions never change — allocate once, not per
        // draw. (The gradients themselves can't be cached: their colours
        // carry the breathing alpha, so they rebuild each draw.)
        private val stopsFromEdge = floatArrayOf(0f, 0.55f, 1f)
        private val stopsToEdge = floatArrayOf(0f, 0.45f, 1f)

        init {
            // Absolutely no background — not null, not a color, nothing.
            background = null
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            animator.start()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            // Rotation resized the window: repaint the frame at the new
            // size on this frame, not at the next breathing tick.
            invalidate()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            colorAnimator?.cancel()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val alpha = animator.animatedValue as Float
            val gp = 32f * resources.displayMetrics.density
            val w = width.toFloat()
            val h = height.toFloat()

            fun white(a: Float) = Color.argb(
                (255 * a * alpha).toInt().coerceIn(0, 255),
                Color.red(currentColor), Color.green(currentColor), Color.blue(currentColor),
            )
            val clear = Color.TRANSPARENT

            // Top — bright at 0px, fades to clear at 32dp
            paint.shader = LinearGradient(
                0f, 0f, 0f, gp,
                intArrayOf(white(0.95f), white(0.25f), clear),
                stopsFromEdge,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, gp, paint)

            // Bottom
            paint.shader = LinearGradient(
                0f, h - gp, 0f, h,
                intArrayOf(clear, white(0.25f), white(0.95f)),
                stopsToEdge,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, h - gp, w, h, paint)

            // Left
            paint.shader = LinearGradient(
                0f, 0f, gp, 0f,
                intArrayOf(white(0.95f), white(0.25f), clear),
                stopsFromEdge,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, gp, h, paint)

            // Right
            paint.shader = LinearGradient(
                w - gp, 0f, w, 0f,
                intArrayOf(clear, white(0.25f), white(0.95f)),
                stopsToEdge,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(w - gp, 0f, w, h, paint)
        }
    }

    private companion object {
        const val TAG = "EdgeGlow"
    }
}
