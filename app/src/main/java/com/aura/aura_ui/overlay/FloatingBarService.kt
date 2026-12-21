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
import android.view.Choreographer
import android.view.Gravity
import android.view.HapticFeedbackConstants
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
import com.aura.aura_ui.presentation.components.PodLiveState
import com.aura.aura_ui.presentation.components.PodMode
import com.aura.aura_ui.presentation.components.PodSfx
import com.aura.aura_ui.presentation.components.PodVoicePhase
import com.aura.aura_ui.presentation.components.podBarLabel
import com.aura.aura_ui.presentation.components.podBarSubLabel
import com.aura.aura_ui.presentation.components.podChipPrompt
import com.aura.aura_ui.presentation.components.podGlowStrength
import com.aura.aura_ui.presentation.components.podHeightDp
import com.aura.aura_ui.presentation.components.podIsExpanded
import com.aura.aura_ui.presentation.components.podLiveState
import com.aura.aura_ui.presentation.components.podModeOnClose
import com.aura.aura_ui.presentation.components.podStatusText
import com.aura.aura_ui.presentation.components.podTimerText
import com.aura.aura_ui.presentation.components.podWaveBarFraction
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceSessionControls
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.voice.RomanticNiNiSound
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

// ============================================================================
// FLOATING BAR (v35 Plasma Core) — Look 6 from Gyan's 10-look preview
// (2026-12-16: "Plasma core acha hai. Bas uske andar jo animation hai
// ushe ache tarah kro. Or usme jo Mic button hai acha icon Krna. Or
// ultra Polished"): deep green-black #0D1F18 pill, mint #D9FFEC text,
// emerald #10B981 mic, border rgba(52,255,170,.35), drifting plasma
// core glow + fluid liquid ribbons inside, drawn originally with
// Views/Canvas (same state logic as the Chat Hub Compose pod):
// compact pill (+ · video · "Ask Sora..." · 44dp state-tint mic with
// a proper vector icon · X, ~92% width, 60dp bar row) springing up
// into the seven state faces — Listening
// (cyan sonar), Thinking (magenta), Speaking (amber), Pause (frosted),
// Screen Share (green, LIVE REC timer, annotate drawing, neon frame),
// Camera Vision (pink; preview itself opens in Camera Vision — an
// overlay window cannot host the camera pipeline, labelled honestly),
// Tools 3x2, Ask panel. A state-pill row at the top of the expanded pod
// is the overlay equivalent of the Quick State Deck; tapping a pill
// switches state for real. Background dims + blurs behind (Android 12+),
// tap outside / drag handle down collapses, X expanded → Idle compact,
// X compact → 64dp restore orb. Yellow italic live caption above the
// pod. Draggable, position remembered, steps aside during calls. Every
// control does real work; gallery/file pickers hand off to Chat Hub.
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
    private var barSubLabel: TextView? = null
    private var waveView: PodWaveView? = null
    private var plusBtn: ImageButton? = null
    private var videoBtn: ImageButton? = null
    private var micBtn: ImageButton? = null
    private var micRing: MicRingView? = null
    private var micSlash: View? = null
    private var inputField: EditText? = null
    private var recTimer: TextView? = null
    private var annotateBtn: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    // v34 FF overlay bar (landscape over game, bottom-left).
    private var ffRoot: LinearLayout? = null
    private var ffInput: EditText? = null
    private var ffMinimized: Boolean = false
    private var ffTts: com.aura.aura_ui.audio.AuraTTSManager? = null
    private var mode: PodMode = PodMode.COMPACT
    private var replyingTo: String = ""
    private var barWidthPx: Int = 0
    private var heightAnimator: ValueAnimator? = null
    private var screenSinceMs: Long = 0L
    private var annotateOn: Boolean = false
    private var lastVoiceFace: String = ""
    private val handler = Handler(Looper.getMainLooper())
    private var toastHide: Runnable? = null

    private fun phase(): PodVoicePhase = when (VoiceStatusRegistry.status.value) {
        AuraStatus.Speaking -> PodVoicePhase.SPEAKING
        AuraStatus.Thinking, AuraStatus.Acting, AuraStatus.Verifying ->
            PodVoicePhase.THINKING
        else -> PodVoicePhase.LISTENING
    }

    private fun liveState(): PodLiveState {
        // v33: SCREEN state = explicit share session, not the Screen
        // Vision permission switch (defaults ON, stuck green frame).
        return podLiveState(
            mode, phase(), VoiceSessionControls.muted,
            ScreenShareSession.active.value,
        )
    }

    private val tick = object : Runnable {
        override fun run() {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val inCall = audio?.mode == AudioManager.MODE_IN_CALL ||
                audio?.mode == AudioManager.MODE_IN_COMMUNICATION
            rootView?.visibility = if (inCall) View.GONE else View.VISIBLE
            // FF bar shows only while FF Mode is active.
            ffRoot?.visibility = if (!inCall &&
                com.aura.aura_ui.gaming.FfMode.enabled.value
            ) {
                View.VISIBLE
            } else {
                View.GONE
            }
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
            val state = liveState()
            podView?.apply {
                podMode = mode
                podPhase = phase()
                liveState = state
                level = VoiceStatusRegistry.audioLevel.value
                glowIntensity = PodGlowPrefs.get(this@FloatingBarService)
            }
            orbView?.level = VoiceStatusRegistry.audioLevel.value
            barLabel?.text = podBarLabel(mode, phase(), muted)
            barSubLabel?.text = podBarSubLabel(mode, phase(), muted)
            waveView?.apply {
                val showWave = mode == PodMode.VOICE && !muted &&
                    phase() != PodVoicePhase.THINKING
                visibility = if (showWave) View.VISIBLE else View.GONE
                podPhase = phase()
                fromColor = if (phase() == PodVoicePhase.SPEAKING) {
                    Color.rgb(94, 234, 212)
                } else {
                    Color.rgb(52, 255, 170)
                }
                toColor = fromColor
                midColor = null
            }
            micSlash?.visibility = if (muted) View.VISIBLE else View.GONE
            micBtn?.background = micBg(muted)
            micRing?.apply {
                ringColor = stateColor(state)
                level = VoiceStatusRegistry.audioLevel.value
                active = mode == PodMode.VOICE && !muted
            }
            // Voice face follows the real session: rebuild when it changes.
            if (mode == PodMode.VOICE) {
                val face = "${phase()}-$muted"
                if (face != lastVoiceFace) {
                    lastVoiceFace = face
                    buildContent(PodMode.VOICE)
                }
            }
            if (mode == PodMode.SCREEN && screenSinceMs > 0L) {
                recTimer?.text = podTimerText(
                    (System.currentTimeMillis() - screenSinceMs) / 1000L,
                )
            }
            handler.postDelayed(this, 150L)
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
        toastHide?.let { handler.removeCallbacks(it) }
        heightAnimator?.cancel()
        // v33: the share frame never outlives the floating bar.
        ScreenShareSession.stop(this)
        rootView?.let { view -> runCatching { windowManager?.removeView(view) } }
        ffRoot?.let { view -> runCatching { windowManager?.removeView(view) } }
        ffRoot = null
        runCatching { ffTts?.stop() }
        runCatching { ffTts?.release() }
        rootView = null
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun stateColor(state: PodLiveState): Int = when (state) {
        // Plasma Core idle is emerald (preview orb #10B981), not blue.
        PodLiveState.IDLE -> Color.rgb(16, 185, 129)
        PodLiveState.LISTENING -> Color.rgb(52, 255, 170)
        PodLiveState.THINKING -> Color.rgb(245, 158, 11)
        PodLiveState.SPEAKING -> Color.rgb(45, 212, 191)
        PodLiveState.PAUSE -> Color.rgb(229, 231, 235)
        PodLiveState.SCREEN -> Color.rgb(34, 197, 94)
        PodLiveState.CAMERA -> Color.rgb(244, 63, 94)
    }

    /** Plasma Core mic: radial #34D399 → #10B981 → #0B8A63 (grey muted). */
    private fun micBg(muted: Boolean): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (muted) {
                intArrayOf(
                    Color.rgb(107, 122, 114), Color.rgb(71, 85, 79),
                    Color.rgb(46, 58, 53),
                )
            } else {
                intArrayOf(
                    Color.rgb(52, 211, 153), Color.rgb(16, 185, 129),
                    Color.rgb(11, 138, 99),
                )
            },
        ).apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(30).toFloat()
            setGradientCenter(0.32f, 0.28f)
            setStroke(dp(1), Color.argb(89, 52, 255, 170))
        }

    private fun circleBg(color: Int, stroke: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun pillBg(color: Int, stroke: Int = Color.argb(61, 255, 255, 255)): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(color)
            setStroke(dp(1), stroke)
        }

    private fun tileBg(tint: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(16).toFloat()
        setColor(Color.rgb(17, 36, 28))
        setStroke(dp(1), Color.argb(90, Color.red(tint), Color.green(tint), Color.blue(tint)))
    }

    private fun iconButton(
        iconRes: Int,
        desc: String,
        sizeDp: Int = 40,
        iconDp: Int = 20,
        tint: Boolean = true,
        onTap: () -> Unit,
    ): ImageButton =
        ImageButton(this).apply {
            setImageResource(iconRes)
            contentDescription = desc
            setBackgroundColor(Color.TRANSPARENT)
            if (tint) setColorFilter(Color.rgb(217, 255, 236))
            // Borderless ripple over the plasma, clipped to the button.
            val ripple = android.util.TypedValue()
            if (theme.resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, ripple, true,
                )
            ) {
                foreground = getDrawable(ripple.resourceId)
            }
            val pad = dp((sizeDp - iconDp) / 2)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            // Tactile press: quick scale-down + haptic tick, spring back.
            // Returning false keeps the click (and drag) working as before.
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        view.animate().scaleX(0.90f).scaleY(0.90f)
                            .setDuration(90L).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(160L)
                            .setInterpolator(OvershootInterpolator(2.2f)).start()
                }
                false
            }
            setOnClickListener { onTap() }
        }

    private fun refreshActiveIcons() {
        fun activeBg(color: Int) = circleBg(
            Color.argb(64, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(150, Color.red(color), Color.green(color), Color.blue(color)),
        )
        plusBtn?.background =
            if (mode == PodMode.TOOLS) activeBg(stateColor(liveState())) else null
        videoBtn?.background =
            if (mode == PodMode.CAMERA) activeBg(stateColor(PodLiveState.CAMERA)) else null
    }

    private fun showToast(text: String) {
        toastText?.text = text
        toastView?.apply {
            background = pillBg(
                Color.argb(235, 13, 31, 24),
                Color.argb(165, Color.red(stateColor(liveState())),
                    Color.green(stateColor(liveState())), Color.blue(stateColor(liveState()))),
            )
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
        handler.postDelayed(hide, 3000L)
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
        // Quote/toast pill (state border + text), just above the pod.
        toastView = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg(Color.argb(235, 13, 31, 24))
            setPadding(dp(15), dp(9), dp(15), dp(9))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(12) }
        }
        toastView?.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_check)
            setColorFilter(Color.rgb(52, 255, 170))
            layoutParams = LinearLayout.LayoutParams(dp(15), dp(15))
        })
        toastText = TextView(this).apply {
            setTextColor(Color.rgb(233, 255, 244))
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

        // Minimized restore orb (64dp, hidden until X on the compact bar).
        orbView = PodOrbView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)).apply {
                gravity = Gravity.END
            }
            setOnClickListener { setMode(PodMode.COMPACT) }
        }
        root.addView(orbView)

        val pod = FlowPillView(this)
        podView = pod
        pod.layoutParams = LinearLayout.LayoutParams(barWidthPx, dp(58))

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

        // Persistent Plasma Core bar (preview dito, everywhere the
        // floating voice bar appears): 58dp, 6dp padding — 44dp
        // emerald mic (white vector icon) · title/sub · waveform ·
        // + · video · X. Nothing oversized.
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, dp(6), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(58),
            )
        }
        // Mic: 44dp emerald circle with white vector icon, a
        // level-reactive listening ring behind it and the red mute
        // slash overlay. 48dp wrap keeps the touch target.
        val micWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        micRing = MicRingView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(48), dp(48))
        }
        micWrap.addView(micRing)
        micBtn = iconButton(
            R.drawable.ic_mic_plasma, "Live Voice",
            sizeDp = 44, iconDp = 21, tint = false,
        ) {
            if (mode == PodMode.VOICE) {
                setMode(PodMode.COMPACT)
            } else {
                VoiceSessionControls.setMuted(false)
                setMode(PodMode.VOICE)
                AuraOverlayService.showAndListen(this@FloatingBarService, "floating_pod")
            }
        }
        micBtn?.background = micBg(muted = false)
        micBtn?.layoutParams = FrameLayout.LayoutParams(
            dp(44), dp(44), Gravity.CENTER,
        )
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
        // Title + sub-label (preview .ask strong/small).
        val labelColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f,
            )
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
        barLabel = TextView(this).apply {
            text = "Ask Sora…"
            setTextColor(Color.rgb(217, 255, 236)) // #D9FFEC
            textSize = 13.5f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        labelColumn.addView(barLabel)
        barSubLabel = TextView(this).apply {
            text = "Tap mic, or type here"
            setTextColor(Color.argb(184, 217, 255, 236))
            textSize = 10.5f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        labelColumn.addView(barSubLabel)
        bar.addView(labelColumn)
        // Waveform: 5 bars while listening/speaking (preview .wave).
        waveView = PodWaveView(this).apply {
            bars = 5
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(22))
        }
        bar.addView(waveView)
        plusBtn = iconButton(R.drawable.ic_add, "Add tools", sizeDp = 36, iconDp = 19) {
            setMode(if (mode == PodMode.TOOLS) PodMode.COMPACT else PodMode.TOOLS)
        }
        bar.addView(plusBtn)
        videoBtn = iconButton(
            R.drawable.ic_videocam, "Camera Vision", sizeDp = 36, iconDp = 19,
        ) {
            setMode(if (mode == PodMode.CAMERA) PodMode.COMPACT else PodMode.CAMERA)
        }
        bar.addView(videoBtn)
        bar.addView(iconButton(R.drawable.ic_close, "Close", sizeDp = 36, iconDp = 19) {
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
            y = prefs.getInt(KEY_Y, dp(24))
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
        runCatching { showFfBar(wm) }
        handler.post(tick)
    }

    /**
     * v34 FF overlay bar — exactly as Gyan's video: Free Fire lobby
     * landscape, dark pill bottom-left over the game, X left,
     * "Ask anything" text field, Iris logo circle right. Tap field
     * -> keyboard; send/enter/logo speaks the typed line immediately
     * in Iris's Lovely Sweet voice and clears. X minimises to the
     * logo circle; tap logo reopens. Shown only while FF Mode is
     * active ("FF mode active" shows, "FF mode band" hides).
     * Honest limit: Android cannot inject TTS into the game's mic;
     * voice plays on the speaker (game mic picks it up if speaker
     * is on) — labelled in R2 Companion settings.
     */
    private fun showFfBar(wm: WindowManager) {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(Color.argb(235, 28, 28, 34))
                setStroke(1, Color.argb(70, 255, 255, 255))
            }
            setPadding(dp(6), dp(6), dp(6), dp(6))
            elevation = dp(8).toFloat()
        }
        val closeBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            background = circleBg(Color.argb(40, 255, 255, 255))
            contentDescription = "Minimise FF bar"
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            setPadding(dp(9), dp(9), dp(9), dp(9))
        }
        val input = EditText(this).apply {
            hint = "Ask anything"
            setHintTextColor(Color.rgb(154, 154, 163))
            setTextColor(Color.WHITE)
            textSize = 15f
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginStart = dp(6)
                marginEnd = dp(6)
            }
        }
        ffInput = input
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.iris_orb_character)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = circleBg(Color.rgb(20, 20, 28))
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            contentDescription = "Send to Sora"
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        fun speakTyped() {
            val line = input.text.toString().trim()
            if (line.isEmpty()) return
            input.setText("")
            // Identity questions still get the honest answer.
            val spoken = if (
                com.aura.aura_ui.gaming.R2Core.isIdentityQuestion(line)
            ) {
                com.aura.aura_ui.gaming.R2Core.identityAnswer(
                    com.aura.aura_ui.gaming.R2Preferences.mood(this),
                )
            } else {
                line // his exact typed line, spoken at once
            }
            val identity = com.aura.aura_ui.voice.neural.NeuralVoiceCatalog
                .byId(com.aura.aura_ui.gaming.R2VoiceStyle.LOVELY_SWEET.identityId)
            val tts = ffTts ?: com.aura.aura_ui.audio.AuraTTSManager(this)
                .also { ffTts = it }
            VoiceStatusRegistry.set(AuraStatus.Speaking)
            tts.speak(
                text = spoken,
                voiceId = identity?.offline ?: "hi-IN-PriyamvadaNeural",
                elevenLabsVoiceId = identity?.online,
                bypassAutoSpeak = true,
                onOutcome = { wasSpoken, _ ->
                    if (!wasSpoken) {
                        // No neural voice available: stay silent (device
                        // voice is never used), put the typed line back
                        // as text and say how to get a voice.
                        if (input.text.isNullOrBlank()) input.setText(line)
                        showToast(
                            "Voice unavailable — add your ElevenLabs key " +
                                "or download the Piper voice in Settings → Voice",
                        )
                    }
                },
                onComplete = { VoiceStatusRegistry.set(AuraStatus.Idle) },
            )
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND ||
                actionId == EditorInfo.IME_ACTION_DONE
            ) {
                speakTyped()
                true
            } else {
                false
            }
        }
        logo.setOnClickListener {
            if (ffMinimized) {
                ffMinimized = false
                closeBtn.visibility = View.VISIBLE
                input.visibility = View.VISIBLE
                ffRoot?.layoutParams = ffParams(dp(340))
                ffRoot?.let { runCatching { wm.updateViewLayout(it, it.layoutParams) } }
            } else {
                speakTyped()
            }
        }
        closeBtn.setOnClickListener {
            // X minimises to just the Iris logo circle.
            ffMinimized = true
            closeBtn.visibility = View.GONE
            input.visibility = View.GONE
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE)
                as? InputMethodManager
            imm?.hideSoftInputFromWindow(input.windowToken, 0)
            ffRoot?.layoutParams = ffParams(dp(56))
            ffRoot?.let { runCatching { wm.updateViewLayout(it, it.layoutParams) } }
        }
        bar.addView(closeBtn)
        bar.addView(input)
        bar.addView(logo)
        ffRoot = bar
        bar.visibility = if (com.aura.aura_ui.gaming.FfMode.enabled.value) {
            View.VISIBLE
        } else {
            View.GONE
        }
        wm.addView(bar, ffParams(dp(340)))
    }

    private fun ffParams(widthPx: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            x = dp(16)
            y = dp(16)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }

    private fun setMode(next: PodMode) {
        val wasExpanded = podIsExpanded(mode)
        mode = next
        if (next == PodMode.VOICE) lastVoiceFace = "${phase()}-${VoiceSessionControls.muted}"
        PodSfx.play(
            this,
            if (podIsExpanded(next)) PodSfx.Kind.EXPAND else PodSfx.Kind.COLLAPSE,
        )
        val expanded = podIsExpanded(next)
        val minimized = next == PodMode.MINIMIZED
        orbView?.visibility = if (minimized) View.VISIBLE else View.GONE
        podView?.visibility = if (minimized) View.GONE else View.VISIBLE
        captionView?.visibility = View.GONE
        contentBox?.visibility = if (expanded) View.VISIBLE else View.GONE
        if (expanded) buildContent(next)
        refreshActiveIcons()
        barLabel?.setTextColor(
            if (next == PodMode.COMPACT) Color.rgb(217, 255, 236)
            else Color.rgb(233, 255, 244),
        )

        // Spring the pod height between compact and the state face.
        podView?.let { pod ->
            val target = dp(podHeightDp(next, liveState()))
            val from = pod.layoutParams.height.takeIf { it > 0 } ?: dp(64)
            heightAnimator?.cancel()
            if (from != target && !minimized) {
                heightAnimator = ValueAnimator.ofInt(from, target).apply {
                    duration = 430L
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
            width = if (minimized) dp(76) else barWidthPx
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
        } else if (wasExpanded) {
            imm?.hideSoftInputFromWindow(inputField?.windowToken, 0)
        }
    }

    /** Deck equivalent: seven state pills; tap switches state for real. */
    private fun statePillRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), dp(8), dp(14), dp(2))
        }
        val active = liveState()
        for (state in PodLiveState.entries) {
            val color = stateColor(state)
            val pill = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = pillBg(
                    if (state == active) {
                        Color.argb(56, Color.red(color), Color.green(color), Color.blue(color))
                    } else {
                        Color.rgb(18, 38, 30)
                    },
                    if (state == active) color else Color.argb(46, 255, 255, 255),
                )
                setPadding(dp(11), dp(6), dp(11), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = dp(8) }
                setOnClickListener { deckStateAction(state) }
            }
            pill.addView(View(this).apply {
                background = circleBg(color)
                layoutParams = LinearLayout.LayoutParams(dp(8), dp(8))
            })
            pill.addView(TextView(this).apply {
                text = state.label
                setTextColor(if (state == active) Color.WHITE else Color.rgb(199, 206, 221))
                textSize = 12f
                if (state == active) setTypeface(null, Typeface.BOLD)
                setPadding(dp(6), 0, 0, 0)
            })
            row.addView(pill)
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun deckStateAction(state: PodLiveState) {
        PodSfx.play(this, PodSfx.Kind.STATE)
        when (state) {
            PodLiveState.IDLE -> setMode(PodMode.COMPACT)
            PodLiveState.LISTENING -> {
                VoiceSessionControls.setMuted(false)
                setMode(PodMode.VOICE)
                AuraOverlayService.showAndListen(this, "floating_pod")
            }
            PodLiveState.THINKING -> {
                if (phase() == PodVoicePhase.THINKING) {
                    setMode(PodMode.VOICE)
                } else {
                    showToast("Thinking tab aayega jab Sora kaam karegi — kuch bhejo")
                    setMode(PodMode.ASK)
                }
            }
            PodLiveState.SPEAKING -> {
                if (phase() == PodVoicePhase.SPEAKING) {
                    setMode(PodMode.VOICE)
                } else {
                    showToast("Abhi Sora bol nahi rahi — kuch poochho, jawab bolegi")
                    setMode(PodMode.ASK)
                }
            }
            PodLiveState.PAUSE -> {
                VoiceSessionControls.setMuted(true)
                setMode(PodMode.VOICE)
            }
            PodLiveState.SCREEN -> {
                startScreenShare()
                setMode(PodMode.SCREEN)
            }
            PodLiveState.CAMERA -> setMode(PodMode.CAMERA)
        }
    }

    /** Drag handle + centred status pill + state pills, atop every face. */
    private fun podHeader(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(7), 0, 0)
        }
        val handleWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(72), dp(18))
        }
        handleWrap.addView(View(this).apply {
            background = pillBg(Color.argb(89, 255, 255, 255), Color.TRANSPARENT)
            layoutParams = FrameLayout.LayoutParams(dp(36), dp(4), Gravity.CENTER)
        })
        var downY = 0f
        handleWrap.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.rawY - downY > dp(36)) {
                        setMode(PodMode.COMPACT)
                    }
                    true
                }
                else -> true
            }
        }
        col.addView(handleWrap)
        val state = liveState()
        val color = stateColor(state)
        val status = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBg(Color.argb(210, 9, 26, 19), color)
            setPadding(dp(13), dp(5), dp(13), dp(5))
        }
        status.addView(View(this).apply {
            background = circleBg(color)
            layoutParams = LinearLayout.LayoutParams(dp(7), dp(7))
        })
        status.addView(TextView(this).apply {
            text = podStatusText(state).removePrefix("● ").removePrefix("✦ ")
            setTextColor(color)
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            letterSpacing = 0.14f
            setPadding(dp(7), 0, 0, 0)
        })
        col.addView(status)
        col.addView(statePillRow())
        return col
    }

    private fun buildContent(forMode: PodMode) {
        val box = contentBox ?: return
        box.removeAllViews()
        recTimer = null
        annotateBtn = null
        box.addView(podHeader())
        when (forMode) {
            PodMode.ASK -> box.addView(buildAsk())
            PodMode.TOOLS -> box.addView(buildTools())
            PodMode.VISION, PodMode.CAMERA -> box.addView(buildCamera())
            PodMode.SCREEN -> box.addView(buildScreen())
            PodMode.VOICE -> box.addView(buildVoice())
            else -> Unit
        }
    }

    private fun buildAsk(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(6))
        }
        col.addView(TextView(this).apply {
            text = "Ask Sora"
            setTextColor(Color.rgb(233, 255, 244))
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
        })
        val fieldRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) }
        }
        inputField = EditText(this).apply {
            hint = "Ask Sora anything..."
            setHintTextColor(DIM)
            setTextColor(Color.WHITE)
            textSize = 15f
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(Color.rgb(15, 34, 26))
                setStroke(dp(1), Color.argb(51, 255, 255, 255))
            }
            setPadding(dp(14), dp(10), dp(14), dp(10))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
            layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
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
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.rgb(52, 255, 170))
            }
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                leftMargin = dp(9)
            }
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
                setTextColor(Color.rgb(233, 255, 244))
                textSize = 13f
                background = pillBg(Color.rgb(20, 42, 33))
                setPadding(dp(14), dp(8), dp(14), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = dp(8) }
                setOnClickListener { action() }
            })
        }
        chip("Design a liquid glass UI") { sendChip(PodChip.DESIGN) }
        chip("Explain plasma shaders") { sendChip(PodChip.PLASMA) }
        chip("Summarize my day") { sendChip(PodChip.SUMMARIZE_DAY) }
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(chips)
        })
        return col
    }

    private fun tile(
        iconRes: Int,
        label: String,
        tint: Int,
        small: Boolean,
        action: () -> Unit,
    ): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = tileBg(tint)
            layoutParams = LinearLayout.LayoutParams(0, if (small) dp(44) else dp(62), 1f)
                .apply { rightMargin = dp(10) }
            setOnClickListener {
                PodSfx.play(this@FloatingBarService, PodSfx.Kind.CLICK)
                action()
            }
        }
        col.addView(ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(tint)
            layoutParams = LinearLayout.LayoutParams(dp(21), dp(21))
        })
        col.addView(TextView(this).apply {
            text = label
            setTextColor(Color.rgb(233, 255, 244))
            textSize = 11.5f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
        return col
    }

    private fun buildTools(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(6), dp(6))
        }
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(tile(R.drawable.ic_photo_camera, "Camera Vision",
            stateColor(PodLiveState.CAMERA), false) { setMode(PodMode.CAMERA) })
        row1.addView(tile(R.drawable.ic_screen_share, "Screen Share",
            stateColor(PodLiveState.SCREEN), false) {
            startScreenShare()
            setMode(PodMode.SCREEN)
        })
        row1.addView(tile(R.drawable.ic_mic, "Live Voice",
            stateColor(PodLiveState.LISTENING), false) {
            VoiceSessionControls.setMuted(false)
            setMode(PodMode.VOICE)
            AuraOverlayService.showAndListen(this, "floating_pod")
        })
        col.addView(row1)
        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        row2.addView(tile(R.drawable.ic_photo_library, "Gallery",
            stateColor(PodLiveState.IDLE), false) {
            handOffToChatHub("gallery", "Opening gallery in Chat Hub")
        })
        row2.addView(tile(R.drawable.ic_folder, "Files",
            Color.rgb(234, 179, 8), false) {
            handOffToChatHub("files", "Opening files in Chat Hub")
        })
        row2.addView(tile(R.drawable.ic_globe, "Deep Think",
            Color.rgb(168, 85, 247), false) {
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("think_deeper", true).apply()
            showToast("Deep Think on — ab gehri soch ke jawab")
            setMode(PodMode.ASK)
        })
        col.addView(row2)
        val row3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        row3.addView(tile(R.drawable.ic_mic, "Voice note", DIM, true) {
            handOffToChatHub("voice_note", "Opening voice note in Chat Hub")
        })
        row3.addView(tile(R.drawable.ic_movie, "Video edit", DIM, true) {
            handOffToChatHub("video_edit", "Opening video edit in Chat Hub")
        })
        col.addView(row3)
        return col
    }

    private fun buildCamera(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(8), dp(18), dp(6))
        }
        val scanWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(150),
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.rgb(10, 10, 18))
                setStroke(dp(1), Color.argb(140, 244, 63, 94))
            }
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
            layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
        })
        col.addView(scanWrap)
        col.addView(TextView(this).apply {
            text = "Camera preview pod ke andar Chat Hub mein khulta hai; " +
                "yahan se full Live Vision khulega."
            setTextColor(DIM)
            textSize = 12.5f
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })
        col.addView(TextView(this).apply {
            text = "Open Camera Vision"
            setTextColor(Color.WHITE)
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            background = pillBg(stateColor(PodLiveState.CAMERA))
            setPadding(dp(18), dp(9), dp(18), dp(9))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
            setOnClickListener { openVision() }
        })
        return col
    }

    private fun buildScreen(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(8), dp(18), dp(6))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.rgb(11, 26, 18))
                setStroke(dp(1), Color.argb(128, 34, 197, 94))
            }
            setPadding(dp(14), dp(9), dp(14), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val recRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        recRow.addView(RecDotView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9))
        })
        recRow.addView(TextView(this).apply {
            text = "LIVE REC"
            setTextColor(Color.rgb(252, 165, 165))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            letterSpacing = 0.12f
            setPadding(dp(8), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        recTimer = TextView(this).apply {
            text = podTimerText(
                if (screenSinceMs > 0L) {
                    (System.currentTimeMillis() - screenSinceMs) / 1000L
                } else {
                    0L
                },
            )
            setTextColor(Color.rgb(233, 255, 244))
            textSize = 14f
            typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
        }
        recRow.addView(recTimer)
        card.addView(recRow)
        card.addView(PodWaveView(this).apply {
            podPhase = PodVoicePhase.LISTENING
            fromColor = stateColor(PodLiveState.SCREEN)
            toColor = Color.rgb(134, 239, 172)
            bars = 21
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(34),
            )
        })
        col.addView(card)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        annotateBtn = pillButton(
            if (annotateOn) "Annotating…" else "Annotate",
            Color.rgb(20, 42, 33), stateColor(PodLiveState.SCREEN),
        ) { toggleAnnotate() }
        row.addView(annotateBtn)
        row.addView(pillButton(
            "Stop Share", Color.rgb(127, 29, 45), Color.rgb(239, 68, 68),
        ) {
            stopScreenShare()
            showToast("Screen Share Stopped")
            setMode(PodMode.COMPACT)
        })
        col.addView(row)
        return col
    }

    private fun pillButton(
        label: String,
        bg: Int,
        stroke: Int,
        textColor: Int = Color.WHITE,
        action: () -> Unit,
    ): TextView = TextView(this).apply {
        text = label
        setTextColor(textColor)
        textSize = 13.5f
        setTypeface(null, Typeface.BOLD)
        gravity = Gravity.CENTER
        background = pillBg(bg, stroke)
        setPadding(dp(17), dp(9), dp(17), dp(9))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { rightMargin = dp(10) }
        setOnClickListener {
            PodSfx.play(this@FloatingBarService, PodSfx.Kind.CLICK)
            action()
        }
    }

    private fun buildVoice(): View {
        val muted = VoiceSessionControls.muted
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(6), dp(20), dp(6))
        }
        when {
            muted -> {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(ImageView(this).apply {
                    setImageResource(R.drawable.ic_mic)
                    setColorFilter(Color.rgb(229, 231, 235))
                    background = circleBg(Color.argb(51, 255, 255, 255))
                    setPadding(dp(15), dp(15), dp(15), dp(15))
                    layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
                })
                val texts = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), 0, dp(10), 0)
                    layoutParams = LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                texts.addView(TextView(this).apply {
                    text = "Session Paused"
                    setTextColor(Color.rgb(233, 255, 244))
                    textSize = 16f
                    setTypeface(null, Typeface.BOLD)
                })
                texts.addView(TextView(this).apply {
                    text = "Mic muted • Frosted standby"
                    setTextColor(DIM)
                    textSize = 12.5f
                })
                row.addView(texts)
                row.addView(pillButton(
                    "Resume", Color.WHITE, Color.WHITE, Color.rgb(11, 16, 32),
                ) {
                    VoiceSessionControls.setMuted(false)
                    showToast("Listening resumed")
                    AuraOverlayService.showAndListen(this, "floating_pod")
                    lastVoiceFace = ""
                })
                col.addView(row)
            }
            phase() == PodVoicePhase.THINKING -> {
                col.addView(ThinkOrbView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
                })
                val steps = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(8), 0, 0)
                }
                listOf(
                    "Analyzing intent", "Synthesizing architecture", "Finalizing answer",
                ).forEachIndexed { i, label ->
                    steps.addView(TextView(this).apply {
                        text = label
                        setTextColor(if (i == 1) Color.WHITE else DIM)
                        textSize = 11.5f
                        if (i == 1) setTypeface(null, Typeface.BOLD)
                        background = pillBg(
                            if (i == 1) {
                                Color.argb(89, 245, 158, 11)
                            } else {
                                Color.rgb(20, 42, 33)
                            },
                            if (i <= 1) {
                                stateColor(PodLiveState.THINKING)
                            } else {
                                Color.argb(51, 255, 255, 255)
                            },
                        )
                        setPadding(dp(11), dp(6), dp(11), dp(6))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { rightMargin = dp(7) }
                    })
                }
                col.addView(HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(steps)
                })
            }
            phase() == PodVoicePhase.SPEAKING -> {
                col.addView(PodWaveView(this).apply {
                    podPhase = PodVoicePhase.SPEAKING
                    fromColor = Color.rgb(250, 204, 21)
                    midColor = Color.rgb(249, 115, 22)
                    toColor = Color.rgb(236, 72, 153)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(46),
                    )
                    setOnClickListener { interrupt() }
                })
                col.addView(TextView(this).apply {
                    text = if (replyingTo.isNotBlank()) {
                        "Replying to: \"${replyingTo.take(60)}\""
                    } else {
                        "Sora is speaking..."
                    }
                    setTextColor(Color.rgb(233, 255, 244))
                    textSize = 13f
                    gravity = Gravity.CENTER
                    maxLines = 2
                    setPadding(0, dp(5), 0, 0)
                })
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(9), 0, 0)
                }
                row.addView(pillButton(
                    "Interrupt", stateColor(PodLiveState.SPEAKING),
                    Color.rgb(253, 230, 138), Color.rgb(42, 21, 3),
                ) { interrupt() })
                row.addView(pillButton(
                    "Pause", Color.rgb(20, 42, 33),
                    stateColor(PodLiveState.SPEAKING),
                ) {
                    VoiceSessionControls.setMuted(true)
                    showToast("Session paused")
                    lastVoiceFace = ""
                })
                col.addView(row)
            }
            else -> {
                col.addView(PodWaveView(this).apply {
                    podPhase = PodVoicePhase.LISTENING
                    fromColor = stateColor(PodLiveState.LISTENING)
                    toColor = stateColor(PodLiveState.IDLE) // emerald
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(54),
                    )
                })
                col.addView(TextView(this).apply {
                    text = "Speak naturally — interrupt anytime."
                    setTextColor(DIM)
                    textSize = 12.5f
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, 0)
                })
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(10), 0, 0)
                }
                row.addView(pillButton(
                    "Pause", Color.rgb(20, 42, 33),
                    stateColor(PodLiveState.LISTENING),
                ) {
                    VoiceSessionControls.setMuted(true)
                    showToast("Session paused")
                    lastVoiceFace = ""
                })
                row.addView(pillButton(
                    "Stop", Color.rgb(127, 29, 45), Color.rgb(239, 68, 68),
                ) {
                    PodSfx.play(this@FloatingBarService, PodSfx.Kind.STOP)
                    VoiceSessionControls.endSession()
                    showToast("Session stopped")
                    setMode(PodMode.COMPACT)
                })
                col.addView(row)
            }
        }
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
            .onFailure { showToast("Camera Vision could not open") }
    }

    private fun startScreenShare() {
        val framed = ScreenShareSession.start(this)
        screenSinceMs = ScreenShareSession.startedAtMs.value
        showToast(
            if (framed) {
                "Screen Share on — green frame shows Sora can see"
            } else {
                "Screen Vision on — banking/password screens stay private"
            },
        )
    }

    private fun stopScreenShare() {
        ScreenShareSession.stop(this)
        annotateOn = false
        screenSinceMs = 0L
    }

    private fun toggleAnnotate() {
        if (annotateOn) {
            AnnotateOverlay.hide(this)
            annotateOn = false
            annotateBtn?.text = "Annotate"
        } else {
            val shown = AnnotateOverlay.show(this) {
                annotateOn = false
                annotateBtn?.text = "Annotate"
            }
            if (shown) {
                annotateOn = true
                annotateBtn?.text = "Annotating…"
                showToast("Annotate on — screen par ungli se draw karo, Done dabao")
            } else {
                showToast("Annotate ke liye overlay permission chahiye")
            }
        }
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
        private val DIM = Color.rgb(168, 199, 186) // muted mint on Plasma Core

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
 * The Plasma Core surface (Look 6): deep green-black #0D1F18, mint text
 * zone, emerald border, a slow drifting plasma-core glow and three
 * fluid liquid ribbons along the bottom (state colour morphing between
 * idle emerald / listening cyan / thinking magenta / speaking amber /
 * pause grey / screen green / camera pink).
 *
 * v35 animation rework ("uske andar jo animation hai ushe ache tarah
 * kro"): vsync-driven via Choreographer (60fps target), phase advanced
 * by real elapsed time so a dropped frame never jumps or stalls the
 * liquid, amplitude follows the REAL voice level with attack/release
 * smoothing, ribbons are quadratic-smoothed curves (no faceted
 * segments, no dots/particles), colour cross-fades exponentially.
 * Battery-light: the frame loop stops entirely when the bar is
 * detached, hidden, minimized or the root is gone (calls), and resumes
 * on the next visible tick. Paints/paths/point buffers are reused.
 */
private class FlowPillView(context: Context) : FrameLayout(context) {
    var podMode: PodMode = PodMode.COMPACT
        set(value) { field = value; ensureAnimating() }
    var podPhase: PodVoicePhase = PodVoicePhase.LISTENING
    var liveState: PodLiveState = PodLiveState.IDLE
        set(value) { field = value; ensureAnimating() }
    var level: Float = 0f
        set(value) { field = value; ensureAnimating() }
    var glowIntensity: Float = 1f

    private val density = resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val clipPath = Path()
    private val points = FloatArray(2 * 97)
    private var phase = 0f
    private var smoothedLevel = 0f
    private var shownColor: Int = Color.rgb(16, 185, 129)
    private var animating = false
    private var lastFrameNs = 0L

    private val frameCallback: Choreographer.FrameCallback = Choreographer.FrameCallback { frameNs ->
        if (!isShown || windowVisibility != View.VISIBLE) {
            animating = false
            lastFrameNs = 0L
            return@FrameCallback
        }
        val dt = if (lastFrameNs == 0L) {
            1f / 60f
        } else {
            ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        }
        lastFrameNs = frameNs
        // Liquid speed per state (rad/s): calm idle, lively voice.
        val speed = when (liveState) {
            PodLiveState.IDLE -> 1.05f
            PodLiveState.LISTENING -> 1.85f
            PodLiveState.THINKING -> 1.45f
            PodLiveState.SPEAKING -> 2.05f
            PodLiveState.PAUSE -> 0.32f
            PodLiveState.SCREEN -> 1.30f
            PodLiveState.CAMERA -> 1.60f
        }
        phase = (phase + speed * dt) % (2f * PI.toFloat())
        // Real amplitude, smoothed: fast attack, gentle release.
        val targetLevel = level.coerceIn(0f, 1f)
        val k = if (targetLevel > smoothedLevel) 16f else 5.5f
        smoothedLevel += (targetLevel - smoothedLevel) * (1f - exp(-dt * k))
        // Exponential colour morph (~0.5s settle), frame-rate independent.
        shownColor = blend(shownColor, stateArgb(liveState), 1f - exp(-dt * 6f))
        invalidate()
        repostFrame()
    }

    private fun repostFrame(): Unit =
        Choreographer.getInstance().postFrameCallback(frameCallback)

    init {
        setWillNotDraw(false)
    }

    private fun ensureAnimating() {
        if (animating || !isAttachedToWindow || !isShown ||
            windowVisibility != View.VISIBLE
        ) {
            return
        }
        animating = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopAnimating() {
        if (!animating) return
        animating = false
        lastFrameNs = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureAnimating()
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) ensureAnimating() else stopAnimating()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == View.VISIBLE) ensureAnimating()
    }

    private fun stateArgb(state: PodLiveState): Int = when (state) {
        PodLiveState.IDLE -> Color.rgb(16, 185, 129) // Plasma Core emerald
        PodLiveState.LISTENING -> Color.rgb(52, 255, 170)
        PodLiveState.THINKING -> Color.rgb(245, 158, 11)
        PodLiveState.SPEAKING -> Color.rgb(45, 212, 191)
        PodLiveState.PAUSE -> Color.rgb(203, 213, 225)
        PodLiveState.SCREEN -> Color.rgb(52, 211, 153)
        PodLiveState.CAMERA -> Color.rgb(244, 63, 94)
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt(),
        )
    }

    private fun argb(alpha: Float, color: Int): Int = Color.argb(
        (alpha.coerceIn(0f, 255f)).toInt(),
        Color.red(color), Color.green(color), Color.blue(color),
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val expanded = podIsExpanded(podMode)
        val radius = if (expanded) 32f * density else h / 2f
        val strength = podGlowStrength(expanded, smoothedLevel, glowIntensity)
        val a = strength.coerceAtMost(1f)

        // Plasma Core body: #0D1F18 with a whisper of vertical depth.
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(248, 18, 42, 32),
                Color.argb(248, 13, 31, 24),
                Color.argb(248, 8, 22, 17),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, fillPaint)

        canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Drifting plasma core (preview ::before: 120px radial #34D399,
        // slow translate + scale, alternate) — here a smooth sinusoidal
        // drift that swells gently with the real voice level.
        val drift = 0.5f + 0.5f * sin(phase * 0.42f)
        val coreX = w * (0.16f + 0.30f * drift)
        val coreY = h * 0.10f
        val coreR = 64f * density *
            (0.92f + 0.14f * sin(phase * 0.42f + 1.2f) + 0.22f * smoothedLevel)
        glowPaint.shader = RadialGradient(
            coreX, coreY, coreR,
            intArrayOf(
                argb(105f * a, shownColor),
                argb(46f * a, shownColor),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(coreX, coreY, coreR, glowPaint)
        // Counter-drifting secondary glow, right side, quieter.
        val core2X = w * (0.86f - 0.20f * drift)
        val core2R = 52f * density * (0.95f + 0.10f * cos(phase * 0.36f))
        glowPaint.shader = RadialGradient(
            core2X, h * 0.92f, core2R,
            intArrayOf(argb(58f * a, shownColor), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(core2X, h * 0.92f, core2R, glowPaint)
        // Inset bottom glow (preview inset box-shadow).
        glowPaint.shader = LinearGradient(
            0f, h * 0.45f, 0f, h,
            intArrayOf(Color.TRANSPARENT, argb(52f * a, shownColor)),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, h * 0.45f, w, h, glowPaint)

        // Fluid liquid ribbons along the bottom.
        val band = ((if (expanded) 84f else 52f) * density).coerceAtMost(h)
        val ampBase = band * (0.34f + 0.30f * a) *
            (0.72f + 0.55f * smoothedLevel)
        val steps = (w / (9f * density)).toInt().coerceIn(40, 96)

        fun ribbon(ampScale: Float, phaseMul: Float, phaseOff: Float, alpha: Float) {
            val amp = ampBase * ampScale
            val baseY = h - band * 0.30f
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val pool = sin(t * PI).toFloat().coerceAtLeast(0f)
                val envelope = 0.30f + 0.70f * pool * pool
                val wave =
                    sin(t * 2f * PI.toFloat() * 1.15f - phase * phaseMul + phaseOff) * 0.58f +
                        sin(t * 2f * PI.toFloat() * 2.30f - phase * phaseMul * 1.55f +
                            phaseOff * 1.7f) * 0.30f +
                        sin(t * 2f * PI.toFloat() * 3.70f - phase * phaseMul * 2.20f +
                            phaseOff * 0.6f) * 0.12f
                points[i * 2] = w * t
                points[i * 2 + 1] = baseY - amp * envelope * (0.55f + 0.45f * wave)
            }
            // Smooth liquid curve: quadratic through segment midpoints.
            fun smoothPath(closeToBottom: Boolean) {
                path.reset()
                if (closeToBottom) path.moveTo(0f, h)
                path.moveTo(points[0], points[1])
                for (i in 1 until steps) {
                    val midX = (points[i * 2] + points[(i + 1) * 2]) / 2f
                    val midY = (points[i * 2 + 1] + points[(i + 1) * 2 + 1]) / 2f
                    path.quadTo(points[i * 2], points[i * 2 + 1], midX, midY)
                }
                path.lineTo(points[steps * 2], points[steps * 2 + 1])
                if (closeToBottom) {
                    path.lineTo(w, h)
                    path.close()
                }
            }
            val mid = blend(shownColor, Color.rgb(217, 255, 236), 0.42f)
            smoothPath(closeToBottom = true)
            wavePaint.shader = LinearGradient(
                0f, baseY - amp, 0f, h,
                intArrayOf(
                    argb(10f * alpha, shownColor),
                    argb(120f * alpha, shownColor),
                    argb(205f * alpha, mid),
                    argb(225f * alpha, Color.rgb(217, 255, 236)),
                ),
                floatArrayOf(0f, 0.45f, 0.82f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawPath(path, wavePaint)
            // Bright crest line riding the liquid surface.
            smoothPath(closeToBottom = false)
            crestPaint.shader = null
            crestPaint.color = argb(175f * alpha, blend(shownColor, Color.WHITE, 0.55f))
            crestPaint.strokeWidth = 1.4f * density
            canvas.drawPath(path, crestPaint)
        }
        ribbon(1.28f, 0.52f, 1.9f, 0.34f * a)
        ribbon(1.00f, 0.82f, 0.7f, 0.58f * a)
        ribbon(0.70f, 1.22f, 0f, 0.92f * a)

        if (liveState == PodLiveState.SPEAKING) {
            wavePaint.shader = LinearGradient(
                0f, 0f, w, 0f,
                intArrayOf(
                    Color.argb((34 * a).toInt(), 153, 246, 228),
                    Color.argb((40 * a).toInt(), 45, 212, 191),
                    Color.argb((34 * a).toInt(), 52, 211, 153),
                ),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawOval(RectF(w * 0.04f, h * 0.45f, w * 0.96f, h * 1.05f), wavePaint)
        }
        if (liveState == PodLiveState.PAUSE) {
            wavePaint.shader = null
            wavePaint.color = Color.argb(30, 255, 255, 255)
            canvas.drawRect(0f, 0f, w, h, wavePaint)
        }
        canvas.restore()

        // Specular glass edge: soft white sheen along the top rim.
        crestPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.42f,
            intArrayOf(Color.argb(84, 255, 255, 255), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP,
        )
        crestPaint.strokeWidth = 1f * density
        val inset = 0.8f * density
        canvas.drawRoundRect(
            inset, inset, w - inset, h - inset,
            radius - inset, radius - inset, crestPaint,
        )
        // Plasma border (preview rgba(52,255,170,.35) at idle, state
        // colour while live), brighter as the voice level rises.
        crestPaint.shader = null
        crestPaint.color = argb(96f + 84f * a, shownColor)
        crestPaint.strokeWidth = 1f * density
        canvas.drawRoundRect(
            0.5f * density, 0.5f * density,
            w - 0.5f * density, h - 0.5f * density,
            radius, radius, crestPaint,
        )
    }
}

/**
 * Listening ring behind the mic button: two soft expanding rings whose
 * reach follows the real voice level. Animates only while a voice
 * session is live and the bar is shown; otherwise a faint static ring.
 */
private class MicRingView(context: Context) : View(context) {
    var active: Boolean = false
        set(value) {
            val changed = field != value
            field = value
            // Ensure even when unchanged: resumes after a call hid the bar.
            if (value) ensureAnimating()
            else if (changed) { stopAnimating(); invalidate() }
        }
    var ringColor: Int = Color.rgb(52, 255, 170)
    var level: Float = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private var phase = 0f
    private var smoothedLevel = 0f
    private var animating = false
    private var lastFrameNs = 0L

    private val frameCallback: Choreographer.FrameCallback = Choreographer.FrameCallback { frameNs ->
        if (!active || !isShown || windowVisibility != View.VISIBLE) {
            animating = false
            lastFrameNs = 0L
            return@FrameCallback
        }
        val dt = if (lastFrameNs == 0L) 1f / 60f
        else ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastFrameNs = frameNs
        phase = (phase + dt * 0.85f) % 1f
        val target = level.coerceIn(0f, 1f)
        val k = if (target > smoothedLevel) 16f else 5.5f
        smoothedLevel += (target - smoothedLevel) * (1f - exp(-dt * k))
        invalidate()
        repostFrame()
    }

    private fun repostFrame(): Unit =
        Choreographer.getInstance().postFrameCallback(frameCallback)

    private fun ensureAnimating() {
        if (animating || !active || !isAttachedToWindow || !isShown ||
            windowVisibility != View.VISIBLE
        ) {
            return
        }
        animating = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopAnimating() {
        if (!animating) return
        animating = false
        lastFrameNs = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureAnimating()
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val density = resources.displayMetrics.density
        val baseR = 22.5f * density
        if (!active) {
            paint.color = Color.argb(46, 217, 255, 236)
            paint.strokeWidth = 1f * density
            canvas.drawCircle(cx, cy, baseR, paint)
            return
        }
        for (i in 0..1) {
            val t = (phase + i * 0.5f) % 1f
            val reach = (2.5f + 5f * smoothedLevel) * density
            val r = baseR - reach + reach * 2f * t
            val alpha = ((1f - t) * (90f + 110f * smoothedLevel)).toInt()
                .coerceIn(0, 255)
            paint.color = Color.argb(
                alpha, Color.red(ringColor), Color.green(ringColor),
                Color.blue(ringColor),
            )
            paint.strokeWidth = (1.6f - 0.7f * t) * density
            canvas.drawCircle(cx, cy, r.coerceAtMost(width / 2f - density), paint)
        }
    }
}

/** ~17 waveform bars, centre tallest, real level, colour ramp across bars. */
private class PodWaveView(context: Context) : View(context) {
    var podPhase: PodVoicePhase = PodVoicePhase.LISTENING
    var fromColor: Int = Color.rgb(52, 255, 170)
    var midColor: Int? = null
    var toColor: Int = Color.rgb(16, 185, 129)
    var bars: Int = 17
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var tick = 0f
    private var smoothedLevel = 0f
    private var animating = false
    private var lastFrameNs = 0L

    // Vsync/dt loop (v35): smooth at 60fps, stops off-screen.
    private val frameCallback: Choreographer.FrameCallback = Choreographer.FrameCallback { frameNs ->
        if (!isShown || windowVisibility != View.VISIBLE) {
            animating = false
            lastFrameNs = 0L
            return@FrameCallback
        }
        val dt = if (lastFrameNs == 0L) 1f / 60f
        else ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastFrameNs = frameNs
        tick = (tick + dt * 4.8f) % (2f * PI.toFloat())
        val target = VoiceStatusRegistry.audioLevel.value.coerceIn(0f, 1f)
        val k = if (target > smoothedLevel) 16f else 5.5f
        smoothedLevel += (target - smoothedLevel) * (1f - exp(-dt * k))
        invalidate()
        repostFrame()
    }

    private fun repostFrame(): Unit =
        Choreographer.getInstance().postFrameCallback(frameCallback)

    private fun ensureAnimating() {
        if (animating || !isAttachedToWindow || !isShown ||
            windowVisibility != View.VISIBLE
        ) {
            return
        }
        animating = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureAnimating()
    }

    override fun onDetachedFromWindow() {
        if (animating) {
            animating = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
        super.onDetachedFromWindow()
    }

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
    )

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == View.VISIBLE) ensureAnimating()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val level = smoothedLevel
        val gap = w / bars
        val barW = (gap * 0.46f).coerceAtMost(7f * resources.displayMetrics.density)
        for (i in 0 until bars) {
            val frac = podWaveBarFraction(i, bars, level, podPhase, tick)
            val barH = (h * frac).coerceAtLeast(5f)
            val x = gap * i + (gap - barW) / 2f
            val y = (h - barH) / 2f
            val t = if (bars <= 1) 0f else i.toFloat() / (bars - 1)
            val mid = midColor
            val color = when {
                mid == null -> blend(fromColor, toColor, t)
                t < 0.5f -> blend(fromColor, mid, t * 2f)
                else -> blend(mid, toColor, (t - 0.5f) * 2f)
            }
            paint.shader = LinearGradient(
                0f, y, 0f, y + barH,
                intArrayOf(blend(color, Color.WHITE, 0.35f), color),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(x, y, x + barW, y + barH, barW / 2f, barW / 2f, paint)
        }
    }
}

/** Blinking red LIVE REC dot. */
private class RecDotView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pulse = 0f
    private var lastFrameMs = 0L

    override fun onDraw(canvas: Canvas) {
        val a = 0.2f + 0.8f * (0.5f + 0.5f * sin(pulse))
        paint.color = Color.argb((255 * a).toInt(), 239, 68, 68)
        canvas.drawCircle(width / 2f, height / 2f, width / 2f, paint)
        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 50L) {
            lastFrameMs = now
            pulse = (pulse + 0.22f) % (2f * PI.toFloat())
        }
        postInvalidateDelayed(50L)
    }
}

/** Glowing pulsing purple thinking orb. */
private class ThinkOrbView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pulse = 0f
    private var lastFrameMs = 0L

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = width / 2f * (0.82f + 0.14f * sin(pulse))
        paint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                Color.argb(128, 245, 158, 11),
                Color.argb(64, 217, 119, 6),
                Color.TRANSPARENT,
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = RadialGradient(
            cx, cy * 0.85f, r * 0.62f,
            intArrayOf(
                Color.rgb(254, 243, 199),
                Color.rgb(245, 158, 11),
                Color.rgb(146, 64, 14),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r * 0.62f, paint)
        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 40L) {
            lastFrameMs = now
            pulse = (pulse + 0.16f) % (2f * PI.toFloat())
        }
        postInvalidateDelayed(40L)
    }
}

/** Thirds grid + dashed focus square + travelling scan line (pink). */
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
        // Thirds grid.
        paint.pathEffect = null
        paint.shader = null
        paint.color = Color.argb(56, 255, 255, 255)
        paint.strokeWidth = 1f
        for (i in 1..2) {
            canvas.drawLine(w * i / 3f, 0f, w * i / 3f, h, paint)
            canvas.drawLine(0f, h * i / 3f, w, h * i / 3f, paint)
        }
        val inset = 14f * resources.displayMetrics.density
        paint.color = Color.rgb(244, 63, 94)
        paint.strokeWidth = 2.2f
        paint.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
        canvas.drawRoundRect(inset, inset, w - inset, h - inset, 14f, 14f, paint)
        paint.pathEffect = null
        val y = inset + scan * (h - inset * 2)
        paint.shader = LinearGradient(
            inset, 0f, w - inset, 0f,
            intArrayOf(Color.TRANSPARENT, Color.rgb(244, 63, 94), Color.TRANSPARENT),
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

/**
 * Minimized restore orb, Plasma Core style: emerald core with a
 * drifting plasma glow, specular highlight and the Iris eye mark.
 * Vsync/dt animation, level-reactive, stops when hidden/detached.
 */
private class PodOrbView(context: Context) : View(context) {
    var level: Float = 0f
        set(value) { field = value; ensureAnimating() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var phase = 0f
    private var smoothedLevel = 0f
    private var animating = false
    private var lastFrameNs = 0L

    private val frameCallback: Choreographer.FrameCallback = Choreographer.FrameCallback { frameNs ->
        if (!isShown || windowVisibility != View.VISIBLE) {
            animating = false
            lastFrameNs = 0L
            return@FrameCallback
        }
        val dt = if (lastFrameNs == 0L) 1f / 60f
        else ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastFrameNs = frameNs
        phase = (phase + dt * 1.15f) % (2f * PI.toFloat())
        val target = level.coerceIn(0f, 1f)
        val k = if (target > smoothedLevel) 16f else 5.5f
        smoothedLevel += (target - smoothedLevel) * (1f - exp(-dt * k))
        invalidate()
        repostFrame()
    }

    private fun repostFrame(): Unit =
        Choreographer.getInstance().postFrameCallback(frameCallback)

    private fun ensureAnimating() {
        if (animating || !isAttachedToWindow || !isShown ||
            windowVisibility != View.VISIBLE
        ) {
            return
        }
        animating = true
        lastFrameNs = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopAnimating() {
        if (!animating) return
        animating = false
        lastFrameNs = 0L
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ensureAnimating()
    }

    override fun onDetachedFromWindow() {
        stopAnimating()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == View.VISIBLE) ensureAnimating()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val density = resources.displayMetrics.density
        val cx = w / 2f
        val cy = h / 2f
        val r = w / 2f - 2f * density
        val breathe = 0.5f + 0.5f * sin(phase)
        // Outer emerald halo, swelling with the real voice level.
        val haloA = (0.30f + 0.25f * breathe + 0.45f * smoothedLevel)
            .coerceIn(0.1f, 1f)
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(
                Color.argb((130 * haloA).toInt(), 52, 211, 153),
                Color.argb((60 * haloA).toInt(), 16, 185, 129),
                Color.TRANSPARENT,
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, paint)
        // Emerald core (#10B981 family) with drifting light.
        val lightX = cx + r * 0.28f * sin(phase * 0.7f)
        paint.shader = RadialGradient(
            lightX, cy - r * 0.34f, r * 0.92f,
            intArrayOf(
                Color.rgb(110, 231, 183),
                Color.rgb(16, 185, 129),
                Color.rgb(6, 78, 59),
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r * 0.84f, paint)
        paint.shader = null
        // Specular highlight.
        paint.color = Color.argb(70, 255, 255, 255)
        canvas.drawOval(
            RectF(
                cx - r * 0.52f, cy - r * 0.72f,
                cx - r * 0.08f, cy - r * 0.42f,
            ),
            paint,
        )
        // Mint rim.
        paint.style = Paint.Style.STROKE
        paint.color = Color.argb(120, 217, 255, 236)
        paint.strokeWidth = 1f * density
        canvas.drawCircle(cx, cy, r * 0.84f, paint)
        // Iris eye mark: ring + pupil.
        paint.color = Color.WHITE
        paint.strokeWidth = 2.6f * density / 2f + 1.3f
        canvas.drawCircle(cx, cy, r * 0.36f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, r * 0.13f, paint)
    }
}
