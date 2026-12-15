package com.aura.aura_ui.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

// ============================================================================
// SCREEN SHARE FRAME + ANNOTATE (v31 Iris Live pod) — while Screen Share
// is really on (Screen Vision switch), a neon-green inset frame glows
// around the whole screen (Edge Light style) so it is always obvious Iris
// can see the screen; stopping the share removes it. Annotate opens a
// real full-screen drawing layer (finger strokes over other apps) with
// Clear / Done; strokes live only while annotating and are never saved
// or sent anywhere. Both need the overlay permission; without it the
// callers say so honestly and the in-app frame is used instead.
// ============================================================================

object ScreenShareFrame {
    private var view: View? = null

    val isShowing: Boolean get() = view != null

    fun show(context: Context): Boolean {
        if (view != null) return true
        if (!Settings.canDrawOverlays(context)) return false
        val app = context.applicationContext
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: return false
        val frame = object : View(app) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
            }
            private var pulse = 0f
            private var lastMs = 0L

            override fun onDraw(canvas: Canvas) {
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return
                val d = resources.displayMetrics.density
                val breathe = 0.75f + 0.25f * kotlin.math.sin(pulse)
                // Layered neon-green inset glow, brightest at the edge.
                val passes = listOf(
                    26f to 0.05f, 17f to 0.10f, 10f to 0.20f, 5f to 0.45f, 2.2f to 0.95f,
                )
                for ((widthDp, alpha) in passes) {
                    paint.strokeWidth = widthDp * d
                    paint.color = Color.argb(
                        (255 * alpha * breathe).toInt().coerceIn(0, 255),
                        34, 197, 94,
                    )
                    val inset = paint.strokeWidth / 2f
                    canvas.drawRoundRect(
                        inset, inset, w - inset, h - inset,
                        28f * d, 28f * d, paint,
                    )
                }
                val now = System.currentTimeMillis()
                if (now - lastMs >= 50L) {
                    lastMs = now
                    pulse = (pulse + 0.14f) % (2f * Math.PI.toFloat())
                }
                postInvalidateDelayed(50L)
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        return runCatching {
            wm.addView(frame, params)
            view = frame
            true
        }.getOrDefault(false)
    }

    fun hide(context: Context) {
        val v = view ?: return
        view = null
        runCatching {
            val wm = context.applicationContext
                .getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.removeView(v)
        }
    }
}

/** Real finger-drawing layer for Screen Share Annotate. */
object AnnotateOverlay {
    private var root: FrameLayout? = null

    val isShowing: Boolean get() = root != null

    fun show(context: Context, onDone: () -> Unit): Boolean {
        if (root != null) return true
        if (!Settings.canDrawOverlays(context)) return false
        val app = context.applicationContext
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: return false
        val density = app.resources.displayMetrics.density

        val drawView = object : View(app) {
            private val strokes = mutableListOf<Path>()
            private var current: Path? = null
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = 5f * density
                color = Color.rgb(34, 197, 94)
            }

            fun clear() {
                strokes.clear()
                current = null
                invalidate()
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        current = Path().apply { moveTo(event.x, event.y) }
                        strokes.add(current!!)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        current?.lineTo(event.x, event.y)
                        invalidate()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        current = null
                    }
                }
                return true
            }

            override fun onDraw(canvas: Canvas) {
                for (path in strokes) canvas.drawPath(path, paint)
            }
        }

        val container = FrameLayout(app)
        container.addView(
            drawView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        fun pill(label: String, gravity: Int, action: () -> Unit): TextView =
            TextView(app).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = 999f * density
                    setColor(Color.argb(235, 10, 26, 18))
                    setStroke((1.2f * density).toInt(), Color.rgb(34, 197, 94))
                }
                val padH = (16 * density).toInt()
                val padV = (8 * density).toInt()
                setPadding(padH, padV, padH, padV)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    gravity,
                ).apply {
                    topMargin = (36 * density).toInt()
                    leftMargin = (16 * density).toInt()
                    rightMargin = (16 * density).toInt()
                }
                setOnClickListener { action() }
            }
        container.addView(pill("Clear", Gravity.TOP or Gravity.START) { drawView.clear() })
        container.addView(
            pill("Done", Gravity.TOP or Gravity.END) {
                hide(app)
                onDone()
            },
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        return runCatching {
            wm.addView(container, params)
            root = container
            true
        }.getOrDefault(false)
    }

    fun hide(context: Context) {
        val v = root ?: return
        root = null
        runCatching {
            val wm = context.applicationContext
                .getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            wm?.removeView(v)
        }
    }
}
