package com.aura.aura_ui.overlay

import android.animation.ValueAnimator
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.aura.aura_ui.MainActivity
import com.aura.aura_ui.R
import com.aura.aura_ui.data.preferences.ScreenVisionStore
import com.aura.aura_ui.livevision.CameraVisionActivity
import com.aura.aura_ui.presentation.components.PodChip
import com.aura.aura_ui.presentation.components.PodGlowPrefs
import com.aura.aura_ui.presentation.components.PodMode
import com.aura.aura_ui.presentation.components.PodVoicePhase
import com.aura.aura_ui.presentation.components.podBarLabel
import com.aura.aura_ui.presentation.components.podChipPrompt
import com.aura.aura_ui.presentation.components.podColors
import com.aura.aura_ui.presentation.components.podGlowStrength
import com.aura.aura_ui.presentation.components.podIsExpanded
import com.aura.aura_ui.presentation.components.podModeOnClose
import com.aura.aura_ui.presentation.components.podVoiceHeading
import com.aura.aura_ui.presentation.components.podVoiceSubtext
import com.aura.aura_ui.presentation.components.podWaveBarFraction
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceSessionControls
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.voice.RomanticNiNiSound
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// ============================================================================
// FLOATING BAR (v30 Iris Pod) — the approved floating-pod design over other
// apps, drawn originally with Views/Canvas (same state logic as the Chat
// Hub Compose pod): compact dark pill (+ · video · "Ask Iris..." · mic · X,
// ~64dp) with blue-white plasma glow along the bottom edge, springing up to
// a ~256dp card (Ask / Tools / Live Vision / Live Voice) above the
// persistent bottom bar; background dims (blur-behind on Android 12+ where
// the device supports it); tap outside collapses; X expanded collapses,
// X compact minimizes to a glowing blue orb. Every control does real work:
// typed/chip sends go to the overlay brain session (spoken reply), mic
// starts real listening, video opens Camera Vision, tools open the real
// pickers (via a one-shot Chat Hub handoff), mute really gates the mic.
// Yellow italic live caption above the pod. Draggable, position remembered,
// steps aside during calls. Overlay limits: camera preview itself lives in
// Camera Vision (an overlay window cannot host the camera pipeline), and
// gallery/file pickers open in Chat Hub — both labelled in the UI toasts.
// ============================================================================

class FloatingBarService : Service() {

    private var windowManager: WindowManager? = null
    private var rootView: LinearLayout? = null
    private var podView: FlowPillView? = null
    private var contentBox: LinearLayout? = null
    private var captionView: TextView? = null
    private var toastView: LinearLayout? = null
    private var toastText: TextView? = null
    private var orbView: PodOrbView? = null
    private var barLabel: TextView? = null
    private var plusBtn: ImageButton? = null
    private var videoBtn: ImageButton? = null
    private var micBtn: ImageButton? = null
    private var micSlash: View? = null
    private var inputField: EditText? = null
    private var voiceHeading: TextView? = null
    private var voiceSub: TextView? = null
    private var voiceWave: PodWaveView? = null
    private var pillListening: TextView? = null
    private var pillThinking: TextView? = null
    private var pillSpeaking: TextView? = null
    private var stopBtn: ImageButton? = null
    private var muteBtn: ImageButton? = null
    private var params: WindowManager.LayoutParams? = null
    private var mode: PodMode = PodMode.COMPACT
    private var replyingTo: String = ""
    private var barWidthPx: Int = 0
    private var heightAnimator: ValueAnimator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var toastHide: Runnable? = null

    private fun phase(): PodVoicePhase = when (VoiceStatusRegistry.status.value) {
        AuraStatus.Speaking -> PodVoicePhase.SPEAKING
        AuraStatus.Thinking, AuraStatus.Acting, AuraStatus.Verifying ->
            PodVoicePhase.THINKING
        else -> PodVoicePhase.LISTENING
    }

    private val tick = object : Runnable {
        override fun run() {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val inCall = audio?.mode == AudioManager.MODE_IN_CALL ||
                audio?.mode == AudioManager.MODE_IN_COMMUNICATION
            rootView?.visibility = if (inCall) View.GONE else View.VISIBLE
            val caption = VoiceStatusRegistry.caption.value
            captionView?.apply {
                text = caption
                visibility = if (caption.isBlank() || mode == PodMode.MINIMIZED) {
                    View.GONE
                } else {
                    View.VISIBLE
                }
            }
            val muted = VoiceSessionControls.muted
            podView?.apply {
                podMode = mode
                podPhase = phase()
                level = VoiceStatusRegistry.audioLevel.value
                glowIntensity = PodGlowPrefs.get(this@FloatingBarService)
            }
            orbView?.level = VoiceStatusRegistry.audioLevel.value
            barLabel?.text = podBarLabel(mode, phase(), muted)
            micSlash?.visibility = if (muted) View.VISIBLE else View.GONE
            micBtn?.setImageResource(R.drawable.ic_mic)
            // Live Voice pod follows the real session state.
            voiceHeading?.text = podVoiceHeading(phase(), muted)
            voiceSub?.text = podVoiceSubtext(phase(), muted, replyingTo)
            voiceWave?.apply {
                podPhase = phase()
                this.muted = VoiceSessionControls.muted
            }
            setPill(pillListening, phase() == PodVoicePhase.LISTENING && !muted)
            setPill(pillThinking, phase() == PodVoicePhase.THINKING)
            setPill(pillSpeaking, phase() == PodVoicePhase.SPEAKING)
            stopBtn?.visibility =
                if (phase() == PodVoicePhase.SPEAKING) View.VISIBLE else View.GONE
            muteBtn?.background = circleBg(
                if (muted) Color.rgb(77, 20, 32) else Color.rgb(26, 33, 56),
            )
            handler.postDelayed(this, 120L)
        }
    }

    private fun setPill(view: TextView?, active: Boolean) {
        view ?: return
        view.background = pillBg(if (active) BLUE else Color.TRANSPARENT)
        view.setTextColor(if (active) Color.WHITE else DIM)
        view.setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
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
        toastHide?.let { handler.removeCallbacks(it) }
        heightAnimator?.cancel()
        rootView?.let { view -> runCatching { windowManager?.removeView(view) } }
        rootView = null
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun circleBg(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private fun pillBg(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(999).toFloat()
        setColor(color)
        setStroke(dp(1), Color.argb(61, 255, 255, 255))
    }

    private fun tileBg(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(18).toFloat()
        setColor(Color.rgb(22, 28, 46))
        setStroke(dp(1), Color.argb(61, 255, 255, 255))
    }

    private fun iconButton(iconRes: Int, desc: String, onTap: () -> Unit): ImageButton =
        ImageButton(this).apply {
            setImageResource(iconRes)
            contentDescription = desc
            setBackgroundColor(Color.TRANSPARENT)
            setPadding(dp(10), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            setOnClickListener { onTap() }
        }

    private fun refreshActiveIcons() {
        plusBtn?.background =
            if (mode == PodMode.TOOLS) circleBg(BLUE) else null
        videoBtn?.background =
            if (mode == PodMode.VISION) circleBg(BLUE) else null
        micBtn?.background =
            if (mode == PodMode.VOICE) circleBg(BLUE) else null
    }

    private fun showToast(text: String) {
        toastText?.text = text
        toastView?.apply {
            visibility = View.VISIBLE
            alpha = 1f
        }
        toastHide?.let { handler.removeCallbacks(it) }
        val hide = Runnable {
            toastView?.animate()?.alpha(0f)?.setDuration(320)?.withEndAction {
                toastView?.visibility = View.GONE
            }?.start()
        }
        toastHide = hide
        handler.postDelayed(hide, 2600L)
    }

    private fun showBar() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val screenW = com.aura.aura_ui.accessibility.ScreenGeometry.realSizePx(this).first
            .takeIf { it > 0 } ?: dp(360)
        barWidthPx = (screenW * 0.92f).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        // Toast pill (blue check + text), just above the pod.
        toastView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg(Color.argb(230, 20, 26, 42))
            setPadding(dp(14), dp(7), dp(14), dp(7))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8) }
        }
        toastView?.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_check)
            setColorFilter(BLUE)
            layoutParams = LinearLayout.LayoutParams(dp(15), dp(15))
        })
        toastText = TextView(this).apply {
            setTextColor(Color.rgb(244, 246, 255))
            textSize = 12.5f
            maxLines = 1
            setPadding(dp(6), 0, 0, 0)
        }
        toastView?.addView(toastText)
        root.addView(toastView)

        captionView = TextView(this).apply {
            setTextColor(Color.rgb(245, 227, 122))
            textSize = 14f
            setTypeface(typeface, Typeface.ITALIC)
            setPadding(dp(22), dp(2), dp(22), dp(4))
            maxLines = 2
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        root.addView(captionView)

        // Minimized orb (hidden until X on the compact bar).
        orbView = PodOrbView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
            setOnClickListener { setMode(PodMode.COMPACT) }
        }
        root.addView(orbView)

        val pod = FlowPillView(this)
        podView = pod
        pod.layoutParams = LinearLayout.LayoutParams(barWidthPx, dp(64))

        val podColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        }
        contentBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
            )
        }
        podColumn.addView(contentBox)

        // Persistent bottom bar: + · video · label · mic · X
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64),
            )
        }
        plusBtn = iconButton(R.drawable.ic_add, "Add tools") {
            setMode(if (mode == PodMode.TOOLS) PodMode.COMPACT else PodMode.TOOLS)
        }
        bar.addView(plusBtn)
        videoBtn = iconButton(R.drawable.ic_videocam, "Live Vision") {
            setMode(if (mode == PodMode.VISION) PodMode.COMPACT else PodMode.VISION)
        }
        bar.addView(videoBtn)
        barLabel = TextView(this).apply {
            text = "Ask Iris..."
            setTextColor(DIM)
            textSize = 15f
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(6), dp(12), dp(6), dp(12))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                setMode(
                    when {
                        mode == PodMode.ASK -> PodMode.COMPACT
                        mode == PodMode.COMPACT &&
                            phase() == PodVoicePhase.SPEAKING -> PodMode.VOICE
                        else -> PodMode.ASK
                    },
                )
            }
        }
        bar.addView(barLabel)
        // Mic with red mute slash overlay.
        val micWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        }
        micBtn = iconButton(R.drawable.ic_mic, "Live Voice") {
            if (mode == PodMode.VOICE) {
                setMode(PodMode.COMPACT)
            } else {
                setMode(PodMode.VOICE)
                AuraOverlayService.showAndListen(this@FloatingBarService, "floating_pod")
            }
        }
        micBtn?.layoutParams = FrameLayout.LayoutParams(dp(42), dp(42))
        micWrap.addView(micBtn)
        micSlash = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(Color.rgb(255, 77, 77))
            }
            rotation = -45f
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(dp(26), dp(3), Gravity.CENTER)
        }
        micWrap.addView(micSlash)
        bar.addView(micWrap)
        bar.addView(iconButton(R.drawable.ic_close, "Close") {
            val next = podModeOnClose(mode)
            if (next == PodMode.MINIMIZED) {
                RomanticNiNiSound.muted = true
                RomanticNiNiSound.cancelPending()
            }
            setMode(next)
        })
        podColumn.addView(bar)
        pod.addView(podColumn)
        root.addView(pod)

        val layoutParams = WindowManager.LayoutParams(
            barWidthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = prefs.getInt(KEY_Y, dp(28))
        }
        params = layoutParams

        // Tap outside the expanded pod collapses it.
        root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE && podIsExpanded(mode)) {
                setMode(PodMode.COMPACT)
                true
            } else {
                false
            }
        }

        // Drag vertically to reposition; taps still reach buttons.
        var downY = 0f
        var startY = 0
        var dragging = false
        pod.setOnTouchListener { _, event ->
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
                    if (dragging) prefs.edit().putInt(KEY_Y, layoutParams.y).apply()
                    dragging
                }
                else -> false
            }
        }

        wm.addView(root, layoutParams)
        rootView = root
        handler.post(tick)
    }

    private fun setMode(next: PodMode) {
        mode = next
        val expanded = podIsExpanded(next)
        val minimized = next == PodMode.MINIMIZED
        orbView?.visibility = if (minimized) View.VISIBLE else View.GONE
        podView?.visibility = if (minimized) View.GONE else View.VISIBLE
        captionView?.visibility = View.GONE
        contentBox?.visibility = if (expanded) View.VISIBLE else View.GONE
        if (expanded) buildContent(next)
        refreshActiveIcons()
        barLabel?.setTextColor(if (next == PodMode.COMPACT) DIM else Color.rgb(244, 246, 255))

        // Spring the pod height between compact and card.
        podView?.let { pod ->
            val target = if (expanded) dp(256) else dp(64)
            val from = pod.layoutParams.height.takeIf { it > 0 } ?: dp(64)
            heightAnimator?.cancel()
            if (from != target && !minimized) {
                heightAnimator = ValueAnimator.ofInt(from, target).apply {
                    duration = 420L
                    interpolator = OvershootInterpolator(0.55f)
                    addUpdateListener { anim ->
                        pod.layoutParams.height = anim.animatedValue as Int
                        pod.requestLayout()
                    }
                    start()
                }
            } else {
                pod.layoutParams.height = target
                pod.requestLayout()
            }
        }

        // Window: dim + blur behind while expanded, watch outside taps;
        // focusable only while expanded (typing), never stealing the app
        // underneath when compact/minimized.
        params?.apply {
            width = if (minimized) dp(72) else barWidthPx
            flags = if (expanded) {
                var f = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_DIM_BEHIND
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    f = f or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                    blurBehindRadius = dp(36)
                }
                dimAmount = 0.45f
                f
            } else {
                dimAmount = 0f
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
        }
        rootView?.let { runCatching { windowManager?.updateViewLayout(it, params) } }

        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (next == PodMode.ASK) {
            inputField?.requestFocus()
            inputField?.post {
                imm?.showSoftInput(inputField, InputMethodManager.SHOW_IMPLICIT)
            }
        } else {
            imm?.hideSoftInputFromWindow(inputField?.windowToken, 0)
        }
    }

    private fun buildContent(forMode: PodMode) {
        val box = contentBox ?: return
        box.removeAllViews()
        voiceHeading = null; voiceSub = null; voiceWave = null
        pillListening = null; pillThinking = null; pillSpeaking = null
        stopBtn = null; muteBtn = null
        when (forMode) {
            PodMode.ASK -> box.addView(buildAsk())
            PodMode.TOOLS -> box.addView(buildTools())
            PodMode.VISION -> box.addView(buildVision())
            PodMode.VOICE -> box.addView(buildVoice())
            else -> Unit
        }
    }

    private fun buildAsk(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(6))
        }
        col.addView(TextView(this).apply {
            text = "Ask Iris"
            setTextColor(Color.rgb(244, 246, 255))
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
        })
        val fieldRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg(Color.rgb(20, 26, 44))
            setPadding(dp(16), dp(5), dp(5), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) }
        }
        inputField = EditText(this).apply {
            hint = "Type anything..."
            setHintTextColor(DIM)
            setTextColor(Color.WHITE)
            textSize = 15f
            setBackgroundColor(Color.TRANSPARENT)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendText()
                    true
                } else {
                    false
                }
            }
        }
        fieldRow.addView(inputField)
        fieldRow.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_up)
            contentDescription = "Send"
            background = circleBg(BLUE)
            setPadding(dp(9), dp(9), dp(9), dp(9))
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
            setOnClickListener { sendText() }
        })
        col.addView(fieldRow)

        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(14), 0, 0)
        }
        fun chip(label: String, action: () -> Unit) {
            chips.addView(TextView(this).apply {
                text = label
                setTextColor(Color.rgb(244, 246, 255))
                textSize = 13f
                background = pillBg(Color.rgb(26, 33, 56))
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = dp(8) }
                setOnClickListener { action() }
            })
        }
        chip("Explain this") { sendChip(PodChip.EXPLAIN) }
        chip("Summarize") { sendChip(PodChip.SUMMARIZE) }
        chip("Voice mode") {
            setMode(PodMode.VOICE)
            AuraOverlayService.showAndListen(this, "floating_pod")
        }
        chip("Brainstorm") { sendChip(PodChip.BRAINSTORM) }
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        })
        return col
    }

    private fun tile(iconRes: Int, label: String, small: Boolean, action: () -> Unit): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = tileBg()
            layoutParams = LinearLayout.LayoutParams(0, if (small) dp(52) else dp(84), 1f)
                .apply { rightMargin = dp(10) }
            setOnClickListener { action() }
        }
        col.addView(ImageView(this).apply {
            setImageResource(iconRes)
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        })
        col.addView(TextView(this).apply {
            text = label
            setTextColor(Color.rgb(244, 246, 255))
            textSize = 12.5f
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, 0)
        })
        return col
    }

    private fun buildTools(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(6), dp(6))
        }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(tile(R.drawable.ic_photo_camera, "Camera", false) { openVision() })
        row1.addView(tile(R.drawable.ic_photo_library, "Gallery", false) {
            handOffToChatHub("gallery", "Opening gallery in Chat Hub")
        })
        row1.addView(tile(R.drawable.ic_folder, "Files", false) {
            handOffToChatHub("files", "Opening files in Chat Hub")
        })
        row1.addView(tile(R.drawable.ic_screen_share, "Screen", false) { toggleScreenVision() })
        col.addView(row1)
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        row2.addView(tile(R.drawable.ic_mic, "Voice note", true) {
            handOffToChatHub("voice_note", "Opening voice note in Chat Hub")
        })
        row2.addView(tile(R.drawable.ic_movie, "Video edit", true) {
            handOffToChatHub("video_edit", "Opening video edit in Chat Hub")
        })
        col.addView(row2)
        return col
    }

    private fun buildVision(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        val badge = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        badge.addView(View(this).apply {
            background = circleBg(Color.rgb(255, 77, 77))
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8))
        })
        badge.addView(TextView(this).apply {
            text = "LIVE VISION"
            setTextColor(Color.rgb(244, 246, 255))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            letterSpacing = 0.16f
            setPadding(dp(7), 0, 0, 0)
        })
        col.addView(badge)
        val scanWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(86), dp(86))
                .apply { topMargin = dp(8) }
            setOnClickListener { openVision() }
        }
        scanWrap.addView(PodScanView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
        })
        scanWrap.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_videocam)
            layoutParams = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER)
        })
        col.addView(scanWrap)
        col.addView(TextView(this).apply {
            text = "Point camera at anything — Iris will describe it live."
            setTextColor(DIM)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })
        col.addView(TextView(this).apply {
            text = "Open Live Vision"
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            background = pillBg(BLUE)
            setPadding(dp(16), dp(7), dp(16), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            setOnClickListener { openVision() }
        })
        return col
    }

    private fun buildVoice(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(12), dp(18), dp(6))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(View(this).apply {
            background = circleBg(Color.rgb(125, 211, 252))
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8))
        })
        voiceHeading = TextView(this).apply {
            text = podVoiceHeading(phase(), VoiceSessionControls.muted)
            setTextColor(Color.rgb(244, 246, 255))
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(7), 0, 0, 0)
        }
        head.addView(voiceHeading)
        col.addView(head)
        voiceSub = TextView(this).apply {
            text = podVoiceSubtext(phase(), VoiceSessionControls.muted, replyingTo)
            setTextColor(DIM)
            textSize = 12.5f
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, dp(4), 0, 0)
        }
        col.addView(voiceSub)
        voiceWave = PodWaveView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(58),
            )
            setOnClickListener {
                if (phase() == PodVoicePhase.SPEAKING) interrupt()
            }
        }
        col.addView(voiceWave)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val pills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = pillBg(Color.rgb(20, 26, 44))
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        fun pill(label: String): TextView = TextView(this).apply {
            text = label
            textSize = 11.5f
            setTextColor(DIM)
            setPadding(dp(11), dp(5), dp(11), dp(5))
        }
        pillListening = pill("Listening")
        pillThinking = pill("Thinking")
        pillSpeaking = pill("Speaking")
        pills.addView(pillListening)
        pills.addView(pillThinking)
        pills.addView(pillSpeaking)
        row.addView(pills)
        muteBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_mic)
            contentDescription = "Pause or resume voice"
            background = circleBg(Color.rgb(26, 33, 56))
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                .apply { leftMargin = dp(8) }
            setOnClickListener {
                val nowMuted = !VoiceSessionControls.muted
                VoiceSessionControls.setMuted(nowMuted)
                showToast(if (nowMuted) "Voice paused" else "Listening resumed")
            }
        }
        row.addView(muteBtn)
        stopBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_stop)
            contentDescription = "Stop speaking"
            background = circleBg(BLUE)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                .apply { leftMargin = dp(8) }
            setOnClickListener { interrupt() }
        }
        row.addView(stopBtn)
        col.addView(row)
        return col
    }

    private fun interrupt() {
        if (AuraOverlayService.interruptAndListen()) {
            showToast("Listening again")
        } else {
            showToast("Nothing is speaking right now")
        }
    }

    private fun sendText() {
        val text = inputField?.text?.toString()?.trim().orEmpty()
        if (text.isBlank()) return
        inputField?.setText("")
        sendToBrain(text)
    }

    private fun sendChip(chip: PodChip) {
        // Current context if there is one (live caption), else a sensible
        // opening prompt — never a fabricated result.
        val prompt = podChipPrompt(chip, VoiceStatusRegistry.caption.value)
        if (prompt.isNotBlank()) sendToBrain(prompt)
    }

    private fun sendToBrain(text: String) {
        replyingTo = text
        showToast("Sent: \"${text.take(42)}\"")
        setMode(PodMode.VOICE)
        // Real route: overlay brain session with the typed seed command;
        // the reply is spoken there and phase/level flow back via the
        // registry, so the pod shows Thinking → Speaking for real.
        AuraOverlayService.show(this, "floating_pod", seedCommand = text)
    }

    private fun openVision() {
        setMode(PodMode.COMPACT)
        runCatching { CameraVisionActivity.open(this, "") }
            .onFailure { showToast("Live Vision could not open") }
    }

    private fun toggleScreenVision() {
        ScreenVisionStore.hydrate(this)
        val now = !ScreenVisionStore.enabled.value
        ScreenVisionStore.setEnabled(this, now)
        showToast(
            if (now) "Screen Vision on — banking/password screens stay private"
            else "Screen Vision off",
        )
    }

    /** Pickers/recording live in Chat Hub; hand off with a one-shot request. */
    private fun handOffToChatHub(tool: String, toast: String) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("pod_pending_tool", tool)
            .putLong("pod_pending_tool_ts", System.currentTimeMillis())
            .apply()
        showToast(toast)
        setMode(PodMode.COMPACT)
        openChatHub()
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
        private val BLUE = Color.rgb(46, 124, 246)
        private val DIM = Color.rgb(154, 163, 184)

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
 * The pod surface: very dark navy glass, thin light border, blue-white
 * plasma glow along the bottom edge (aurora pooling while speaking),
 * same math as the Chat Hub Compose pod. Quantized ~30fps invalidate
 * loop only while attached; reused Path/Paint, no per-frame allocations
 * beyond gradient shaders.
 */
private class FlowPillView(context: Context) : FrameLayout(context) {
    var podMode: PodMode = PodMode.COMPACT
    var podPhase: PodVoicePhase = PodVoicePhase.LISTENING
    var level: Float = 0f
    var glowIntensity: Float = 1f

    private val density = resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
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
        val expanded = podIsExpanded(podMode)
        val radius = if (expanded) 24f * density else h / 2f
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(242, 16, 22, 40),
                Color.argb(242, 10, 14, 28),
                Color.argb(242, 6, 9, 20),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, fillPaint)
        crestPaint.color = Color.argb(61, 255, 255, 255)
        crestPaint.strokeWidth = density
        canvas.drawRoundRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, radius, radius, crestPaint)

        val (deep, bright) = podColors(podMode, podPhase)
        val strength = podGlowStrength(expanded, level, glowIntensity)
        val speaking = podMode == PodMode.VOICE && podPhase == PodVoicePhase.SPEAKING
        val amp = h * (if (speaking) 0.34f else 0.16f) *
            (0.55f + 0.45f * strength.coerceAtMost(1.2f))
        val baseY = h - amp * 0.5f
        val steps = 48
        fun waveY(t: Float): Float {
            val pool = sin(t * PI).toFloat().coerceAtLeast(0f)
            val wave = sin(t * 2f * PI.toFloat() * 1.4f - phase) * 0.62f +
                sin(t * 2f * PI.toFloat() * 2.7f - phase * 1.7f) * 0.38f
            return baseY - amp * pool * (0.55f + 0.45f * wave)
        }
        canvas.save()
        path.reset()
        path.addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
        canvas.clipPath(path)
        if (speaking) {
            val a = strength.coerceAtMost(1f)
            wavePaint.shader = RadialGradient(
                w / 2f, h * 0.92f, w * 0.55f,
                intArrayOf(
                    bright.copy(alpha = 0.20f * a).toArgb(),
                    Color.TRANSPARENT,
                ),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawOval(RectF(w * 0.05f, h * 0.42f, w * 0.95f, h * 1.04f), wavePaint)
        }
        path.reset()
        path.moveTo(0f, h)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            path.lineTo(w * t, waveY(t))
        }
        path.lineTo(w, h)
        path.close()
        val a = strength.coerceAtMost(1f)
        wavePaint.shader = LinearGradient(
            0f, baseY - amp, 0f, h,
            intArrayOf(
                bright.copy(alpha = 0.04f * a).toArgb(),
                deep.copy(alpha = 0.5f * a).toArgb(),
                bright.copy(alpha = 0.95f * a).toArgb(),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, wavePaint)
        path.reset()
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            if (i == 0) path.moveTo(w * t, waveY(t)) else path.lineTo(w * t, waveY(t))
        }
        crestPaint.color = bright.copy(alpha = 0.9f * a).toArgb()
        crestPaint.strokeWidth = 2.4f
        canvas.drawPath(path, crestPaint)
        canvas.restore()

        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 33L) {
            lastFrameMs = now
            phase = (phase + 0.09f) % (2f * PI.toFloat())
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

/** ~25 thin rounded waveform bars dancing with the real voice level. */
private class PodWaveView(context: Context) : View(context) {
    var podPhase: PodVoicePhase = PodVoicePhase.LISTENING
    var muted: Boolean = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var tick = 0f
    private var lastFrameMs = 0L

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val (deep, bright) = podColors(PodMode.VOICE, podPhase)
        val level = if (muted) 0f else VoiceStatusRegistry.audioLevel.value
        val bars = 25
        val gap = w / bars
        val barW = gap * 0.42f
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(bright.toArgb(), deep.toArgb()),
            null, Shader.TileMode.CLAMP,
        )
        for (i in 0 until bars) {
            val frac = podWaveBarFraction(i, bars, level, podPhase, tick)
            val barH = (h * frac).coerceAtLeast(5f)
            val x = gap * i + (gap - barW) / 2f
            val y = (h - barH) / 2f
            canvas.drawRoundRect(x, y, x + barW, y + barH, barW / 2f, barW / 2f, paint)
        }
        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 33L) {
            lastFrameMs = now
            tick = (tick + 0.16f) % (2f * PI.toFloat())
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

/** Dashed focus square + crosshair + travelling scan line. */
private class PodScanView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
    }
    private var scan = 0f
    private var dir = 1f
    private var lastFrameMs = 0L

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val inset = 4f
        paint.color = Color.rgb(125, 211, 252)
        paint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, 14f, 14f, paint)
        paint.pathEffect = null
        paint.color = Color.argb(170, 125, 211, 252)
        paint.strokeWidth = 2f
        canvas.drawLine(w / 2f - 14f, h / 2f, w / 2f + 14f, h / 2f, paint)
        canvas.drawLine(w / 2f, h / 2f - 14f, w / 2f, h / 2f + 14f, paint)
        val y = inset + scan * (h - inset * 2)
        paint.shader = LinearGradient(
            inset, 0f, w - inset, 0f,
            intArrayOf(Color.TRANSPARENT, Color.rgb(103, 232, 249), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP,
        )
        paint.strokeWidth = 3f
        canvas.drawLine(inset + 6f, y, w - inset - 6f, y, paint)
        paint.shader = null
        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 33L) {
            lastFrameMs = now
            scan += dir * 0.016f
            if (scan >= 1f) { scan = 1f; dir = -1f }
            if (scan <= 0f) { scan = 0f; dir = 1f }
        }
        postInvalidateDelayed(33L)
    }
}

/** Minimized glowing blue orb with the original Iris eye mark. */
private class PodOrbView(context: Context) : View(context) {
    var level: Float = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pulse = 0f
    private var lastFrameMs = 0L

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val c = w / 2f
        val r = w / 2f - 2f
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            c, h * 0.38f, r,
            intArrayOf(
                Color.rgb(125, 211, 252),
                Color.rgb(46, 124, 246),
                Color.rgb(11, 30, 75),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(c, h / 2f, r, paint)
        // Halo breathing with the real level.
        val a = (0.35f + 0.4f * sin(pulse) + level.coerceIn(0f, 1f) * 0.4f)
            .coerceIn(0.1f, 1f)
        paint.shader = RadialGradient(
            c, h / 2f, r,
            intArrayOf(Color.argb((140 * a).toInt(), 219, 234, 254), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(c, h / 2f, r, paint)
        paint.shader = null
        // Iris eye mark: ring + pupil.
        paint.style = Paint.Style.STROKE
        paint.color = Color.WHITE
        paint.strokeWidth = 2.4f
        canvas.drawCircle(c, h / 2f, r * 0.42f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(c, h / 2f, r * 0.15f, paint)
        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 50L) {
            lastFrameMs = now
            pulse = (pulse + 0.12f) % (2f * PI.toFloat())
        }
        postInvalidateDelayed(50L)
    }
}
