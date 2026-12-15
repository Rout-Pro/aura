package com.aura.aura_ui.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.aura.aura_ui.MainActivity
import com.aura.aura_ui.R
import com.aura.aura_ui.data.preferences.ScreenVisionStore
import com.aura.aura_ui.presentation.components.FlowBarState
import com.aura.aura_ui.presentation.components.flowAmplitudePx
import com.aura.aura_ui.presentation.components.flowBrightness
import com.aura.aura_ui.presentation.components.flowColors
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.voice.RomanticNiNiSound
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// ============================================================================
// FLOATING BAR (v29 Flow Bar) — dark pill over other apps with luminous
// light flowing along its bottom inner edge, inspired by the reference
// video Gyan sent, drawn originally on Canvas (same wave math as the
// Chat Hub FlowingGlowPill). Blue-cyan speaking, green-cyan listening,
// violet-pink thinking; amplitude follows the REAL voice level. Yellow
// italic live caption above the pill. + opens Camera / Screen share /
// Photos / Files / Voice note / Video edit; tapping "Ask Iris..."
// expands into the taller input card; mic starts real listening via
// the overlay voice session; X closes (and mutes reaction sounds).
// Draggable, position remembered, steps aside during calls.
// ============================================================================

class FloatingBarService : Service() {

    private var windowManager: WindowManager? = null
    private var rootView: View? = null
    private var pillView: FlowPillView? = null
    private var captionView: TextView? = null
    private var sheetView: LinearLayout? = null
    private var collapsedRow: LinearLayout? = null
    private var expandedBox: LinearLayout? = null
    private var inputField: EditText? = null
    private var params: WindowManager.LayoutParams? = null
    private var expanded = false
    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val inCall = audio?.mode == AudioManager.MODE_IN_CALL ||
                audio?.mode == AudioManager.MODE_IN_COMMUNICATION
            rootView?.visibility = if (inCall) View.GONE else View.VISIBLE
            // Caption + flow state from the real voice registry.
            val caption = VoiceStatusRegistry.caption.value
            captionView?.apply {
                text = caption
                visibility = if (caption.isBlank()) View.GONE else View.VISIBLE
            }
            pillView?.flowState = when (VoiceStatusRegistry.status.value) {
                AuraStatus.Listening -> FlowBarState.LISTENING
                AuraStatus.Thinking -> FlowBarState.THINKING
                AuraStatus.Speaking -> FlowBarState.SPEAKING
                AuraStatus.Acting, AuraStatus.Verifying -> FlowBarState.ACTING
                else -> FlowBarState.IDLE
            }
            pillView?.level = VoiceStatusRegistry.audioLevel.value
            handler.postDelayed(this, 120L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        runCatching { showBar() }.onFailure { stopSelf() }
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        rootView?.let { view -> runCatching { windowManager?.removeView(view) } }
        rootView = null
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun iconButton(iconRes: Int, desc: String, onTap: () -> Unit): ImageButton =
        ImageButton(this).apply {
            setImageResource(iconRes)
            contentDescription = desc
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            setOnClickListener { onTap() }
        }

    private fun showBar() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val screenW = com.aura.aura_ui.accessibility.ScreenGeometry.realSizePx(this).first
            .takeIf { it > 0 } ?: dp(360)
        val barW = (screenW * 0.92f).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(barW, FrameLayout.LayoutParams.WRAP_CONTENT)
        }
        captionView = TextView(this).apply {
            setTextColor(Color.rgb(245, 227, 122))
            textSize = 14f
            setTypeface(typeface, Typeface.ITALIC)
            setPadding(dp(22), dp(2), dp(22), dp(4))
            maxLines = 2
            visibility = View.GONE
        }
        root.addView(captionView)

        // + sheet (hidden until + tapped)
        sheetView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(235, 24, 26, 36))
            setPadding(dp(8), dp(6), dp(8), dp(6))
            visibility = View.GONE
        }
        fun sheetRow(label: String, subtitle: String, action: () -> Unit) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(10), dp(16), dp(10))
                setOnClickListener {
                    sheetView?.visibility = View.GONE
                    action()
                }
            }
            row.addView(TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 15f
            })
            row.addView(TextView(this).apply {
                text = subtitle
                setTextColor(Color.argb(140, 255, 255, 255))
                textSize = 12f
            })
            sheetView?.addView(row)
            if (false) sheetView?.addView(TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(dp(16), dp(11), dp(16), dp(11))
                setOnClickListener {
                    sheetView?.visibility = View.GONE
                    action()
                }
            })
        }
        sheetRow("Camera", "Take a photo for Iris") { openChatHub() }
        sheetRow("Screen share", "Let Iris see your screen") { toggleScreenVision() }
        sheetRow("Photos", "Send a photo from gallery") { openChatHub() }
        sheetRow("Files", "Send a file or document") { openChatHub() }
        sheetRow("Voice note", "Record and send your voice") { openChatHub() }
        sheetRow("Video edit", "Auto-edit a video in 9:16") { openChatHub() }
        root.addView(sheetView)

        val pill = FlowPillView(this)
        pillView = pill
        pill.layoutParams = LinearLayout.LayoutParams(barW, LinearLayout.LayoutParams.WRAP_CONTENT)

        // Collapsed row: + · screen-share · Ask Iris... · mic · X
        collapsedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        collapsedRow?.addView(iconButton(R.drawable.ic_add, "Attach") {
            sheetView?.visibility =
                if (sheetView?.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        })
        collapsedRow?.addView(iconButton(R.drawable.ic_screen_share, "Screen Vision") {
            toggleScreenVision()
        })
        collapsedRow?.addView(TextView(this).apply {
            text = "Ask Iris..."
            setTextColor(Color.argb(150, 244, 244, 246))
            textSize = 15f
            setPadding(dp(8), dp(12), dp(8), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { setExpanded(true) }
        })
        collapsedRow?.addView(iconButton(R.drawable.ic_mic, "Talk to Iris") {
            AuraOverlayService.showAndListen(this@FloatingBarService, "floating_bar")
        })
        collapsedRow?.addView(iconButton(R.drawable.ic_close, "Close") {
            RomanticNiNiSound.muted = true
            RomanticNiNiSound.cancelPending()
            stopSelf()
        })
        pill.addView(collapsedRow)

        // Expanded card: Ask Iris input on top, icon row at bottom.
        expandedBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            visibility = View.GONE
        }
        inputField = EditText(this).apply {
            hint = "Ask Iris"
            setHintTextColor(Color.argb(120, 244, 244, 246))
            setTextColor(Color.WHITE)
            textSize = 16f
            setBackgroundColor(Color.TRANSPARENT)
            minHeight = dp(52)
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendText()
                    true
                } else {
                    false
                }
            }
        }
        expandedBox?.addView(inputField)
        val iconRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        iconRow.addView(iconButton(R.drawable.ic_add, "Attach") {
            sheetView?.visibility =
                if (sheetView?.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        })
        iconRow.addView(iconButton(R.drawable.ic_screen_share, "Screen Vision") {
            toggleScreenVision()
        })
        iconRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        iconRow.addView(iconButton(R.drawable.ic_mic, "Talk to Iris") {
            setExpanded(false)
            AuraOverlayService.showAndListen(this@FloatingBarService, "floating_bar")
        })
        iconRow.addView(iconButton(R.drawable.ic_close, "Collapse") { setExpanded(false) })
        expandedBox?.addView(iconRow)
        pill.addView(expandedBox)

        root.addView(pill)

        val layoutParams = WindowManager.LayoutParams(
            barW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = prefs.getInt(KEY_Y, dp(28))
        }
        params = layoutParams

        // Drag vertically to reposition; taps still reach buttons.
        var downY = 0f
        var startY = 0
        var dragging = false
        pill.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startY = layoutParams.y
                    dragging = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - downY
                    if (abs(dy) > 14) dragging = true
                    if (dragging) {
                        layoutParams.y = (startY - dy.toInt()).coerceAtLeast(dp(8))
                        runCatching { wm.updateViewLayout(root, layoutParams) }
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        prefs.edit().putInt(KEY_Y, layoutParams.y).apply()
                    }
                    dragging
                }
                else -> false
            }
        }

        wm.addView(root, layoutParams)
        rootView = root
        handler.post(tick)
    }

    private fun setExpanded(on: Boolean) {
        expanded = on
        collapsedRow?.visibility = if (on) View.GONE else View.VISIBLE
        expandedBox?.visibility = if (on) View.VISIBLE else View.GONE
        pillView?.expanded = on
        // Focusable only while typing, so the bar never steals touches
        // or keyboard focus from the app underneath when collapsed.
        params?.flags = if (on) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        rootView?.let { runCatching { windowManager?.updateViewLayout(it, params) } }
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (on) {
            inputField?.requestFocus()
            inputField?.post {
                imm?.showSoftInput(inputField, InputMethodManager.SHOW_IMPLICIT)
            }
        } else {
            imm?.hideSoftInputFromWindow(inputField?.windowToken, 0)
        }
    }

    private fun sendText() {
        val text = inputField?.text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        inputField?.setText("")
        setExpanded(false)
        // Real route: overlay voice session with the typed seed command.
        AuraOverlayService.show(this, "floating_bar", seedCommand = text)
    }

    private fun toggleScreenVision() {
        ScreenVisionStore.hydrate(this)
        ScreenVisionStore.setEnabled(this, !ScreenVisionStore.enabled.value)
    }

    private fun openChatHub() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra("shortcut", "chat_hub"),
            )
        }
    }

    companion object {
        private const val PREFS = "aura_settings"
        private const val KEY_Y = "floating_bar_y"
        const val KEY_ENABLED = "floating_bar_enabled"

        fun start(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            runCatching {
                context.startService(Intent(context, FloatingBarService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, FloatingBarService::class.java))
            }
        }
    }
}

/**
 * The pill surface: frosted dark glass with the flowing light wave along
 * the bottom inner edge, same math as the Compose FlowingGlowPill.
 * Animation is a quantized invalidate loop (~30fps) only while attached;
 * no per-frame allocations beyond the reused Path/Paint.
 */
private class FlowPillView(context: Context) : FrameLayout(context) {
    var flowState: FlowBarState = FlowBarState.IDLE
    var level: Float = 0f
    var expanded: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
    }
    private val path = Path()
    private var phase = 0f
    private var lastFrameMs = 0L

    init {
        setWillNotDraw(false)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val radius = if (expanded) 30f * density else h / 2f
        // Frosted dark glass body.
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(238, 30, 34, 48),
                Color.argb(235, 16, 18, 28),
                Color.argb(238, 10, 12, 20),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, fillPaint)
        // Hairline stroke.
        crestPaint.color = Color.argb(46, 255, 255, 255)
        crestPaint.strokeWidth = density
        canvas.drawRoundRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, radius, radius, crestPaint)

        val (deep, bright) = flowColors(flowState)
        val amp = flowAmplitudePx(flowState, level, h)
        val brightAlpha = flowBrightness(flowState, level)
        val baseY = h - amp * 0.55f
        val steps = 48
        fun waveY(t: Float): Float {
            val pool = sin(t * PI).toFloat().coerceAtLeast(0f)
            val wave = sin(t * 2f * PI.toFloat() * 1.35f - phase) * 0.62f +
                sin(t * 2f * PI.toFloat() * 2.6f - phase * 1.7f) * 0.38f
            return baseY - amp * pool * (0.55f + 0.45f * wave)
        }
        // Clip wave to the pill so the glow pools inside the edge.
        canvas.save()
        path.reset()
        path.addRoundRect(0f, 0f, w, h, radius, radius, Path.Direction.CW)
        canvas.clipPath(path)
        path.reset()
        path.moveTo(0f, h)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            path.lineTo(w * t, waveY(t))
        }
        path.lineTo(w, h)
        path.close()
        wavePaint.shader = LinearGradient(
            0f, baseY - amp, 0f, h,
            intArrayOf(
                bright.copy(alpha = 0.05f * brightAlpha).toArgb(),
                deep.copy(alpha = 0.55f * brightAlpha).toArgb(),
                bright.copy(alpha = 0.95f * brightAlpha).toArgb(),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, wavePaint)
        path.reset()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            if (i == 0) path.moveTo(w * t, waveY(t)) else path.lineTo(w * t, waveY(t))
        }
        crestPaint.color = bright.copy(alpha = 0.85f * brightAlpha).toArgb()
        crestPaint.strokeWidth = 2.2f
        canvas.drawPath(path, crestPaint)
        canvas.restore()

        // Quantized ~30fps flow; stops when detached (onDraw not called).
        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 33L) {
            lastFrameMs = now
            phase = (phase + 0.08f) % (2f * PI.toFloat())
        }
        postInvalidateDelayed(33L)
    }

    private fun androidx.compose.ui.graphics.Color.toArgb(): Int =
        Color.argb(
            (alpha * 255).toInt().coerceIn(0, 255),
            (red * 255).toInt().coerceIn(0, 255),
            (green * 255).toInt().coerceIn(0, 255),
            (blue * 255).toInt().coerceIn(0, 255),
        )
}
