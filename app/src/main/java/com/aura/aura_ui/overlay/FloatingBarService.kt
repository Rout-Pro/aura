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
import com.aura.aura_ui.presentation.components.PodLiveState
import com.aura.aura_ui.presentation.components.PodMode
import com.aura.aura_ui.presentation.components.PodSfx
import com.aura.aura_ui.presentation.components.PodVoicePhase
import com.aura.aura_ui.presentation.components.podBarLabel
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
import kotlin.math.sin

// ============================================================================
// FLOATING BAR (v31 Iris Live pod) — the approved floating-pod design over
// other apps, drawn originally with Views/Canvas (same state logic as the
// Chat Hub Compose pod): compact dark pill (+ · video · "Ask Iris..." ·
// 48dp state-tint mic · X, ~92% width, 64dp) with liquid plasma ribbons
// along the bottom, springing up into the seven state faces — Listening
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
    private var plusBtn: ImageButton? = null
    private var videoBtn: ImageButton? = null
    private var micBtn: ImageButton? = null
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
            micSlash?.visibility = if (muted) View.VISIBLE else View.GONE
            micBtn?.background = circleBg(
                if (muted) Color.rgb(77, 85, 102) else stateColor(state),
            )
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
        PodLiveState.IDLE -> Color.rgb(47, 123, 255)
        PodLiveState.LISTENING -> Color.rgb(0, 213, 232)
        PodLiveState.THINKING -> Color.rgb(217, 70, 239)
        PodLiveState.SPEAKING -> Color.rgb(245, 158, 11)
        PodLiveState.PAUSE -> Color.rgb(229, 231, 235)
        PodLiveState.SCREEN -> Color.rgb(34, 197, 94)
        PodLiveState.CAMERA -> Color.rgb(244, 63, 94)
    }

    private fun circleBg(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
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
        setColor(Color.rgb(20, 27, 46))
        setStroke(dp(1), Color.argb(90, Color.red(tint), Color.green(tint), Color.blue(tint)))
    }

    private fun iconButton(
        iconRes: Int,
        desc: String,
        sizeDp: Int = 42,
        onTap: () -> Unit,
    ): ImageButton =
        ImageButton(this).apply {
            setImageResource(iconRes)
            contentDescription = desc
            setBackgroundColor(Color.TRANSPARENT)
            val pad = dp((sizeDp - 21) / 2)
            setPadding(pad, pad, pad, pad)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            setOnClickListener { onTap() }
        }

    private fun refreshActiveIcons() {
        plusBtn?.background =
            if (mode == PodMode.TOOLS) circleBg(stateColor(liveState())) else null
        videoBtn?.background =
            if (mode == PodMode.CAMERA) circleBg(stateColor(PodLiveState.CAMERA)) else null
    }

    private fun showToast(text: String) {
        toastText?.text = text
        toastView?.apply {
            background = pillBg(
                Color.argb(230, 13, 19, 34),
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
            background = pillBg(Color.argb(230, 13, 19, 34))
            setPadding(dp(15), dp(9), dp(15), dp(9))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(12) }
        }
        toastView?.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_check)
            setColorFilter(Color.rgb(0, 213, 232))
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

        // Minimized restore orb (64dp, hidden until X on the compact bar).
        orbView = PodOrbView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply {
                gravity = Gravity.END
            }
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

        // Persistent bottom bar: + · video · "Ask Iris..." · mic · X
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
        videoBtn = iconButton(R.drawable.ic_videocam, "Camera Vision") {
            setMode(if (mode == PodMode.CAMERA) PodMode.COMPACT else PodMode.CAMERA)
        }
        bar.addView(videoBtn)
        barLabel = TextView(this).apply {
            text = "Ask Iris..."
            setTextColor(DIM)
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            maxLines = 1
            setPadding(dp(8), dp(12), dp(6), dp(12))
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
        // Mic: 48dp state-tint circle with red mute slash overlay.
        val micWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        }
        micBtn = iconButton(R.drawable.ic_mic, "Live Voice", sizeDp = 48) {
            if (mode == PodMode.VOICE) {
                setMode(PodMode.COMPACT)
            } else {
                VoiceSessionControls.setMuted(false)
                setMode(PodMode.VOICE)
                AuraOverlayService.showAndListen(this@FloatingBarService, "floating_pod")
            }
        }
        micBtn?.layoutParams = FrameLayout.LayoutParams(dp(48), dp(48))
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
            contentDescription = "Send to Iris"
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
        barLabel?.setTextColor(if (next == PodMode.COMPACT) DIM else Color.rgb(244, 246, 255))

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
                        Color.rgb(20, 26, 44)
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
                    showToast("Thinking tab aayega jab Iris kaam karegi — kuch bhejo")
                    setMode(PodMode.ASK)
                }
            }
            PodLiveState.SPEAKING -> {
                if (phase() == PodVoicePhase.SPEAKING) {
                    setMode(PodMode.VOICE)
                } else {
                    showToast("Abhi Iris bol nahi rahi — kuch poochho, jawab bolegi")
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
            background = pillBg(Color.argb(204, 10, 15, 30), color)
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
            text = "Ask Iris"
            setTextColor(Color.rgb(244, 246, 255))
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
            hint = "Ask Iris anything..."
            setHintTextColor(DIM)
            setTextColor(Color.WHITE)
            textSize = 15f
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(Color.rgb(17, 24, 48))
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
                setColor(Color.rgb(0, 213, 232))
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
                setTextColor(Color.rgb(244, 246, 255))
                textSize = 13f
                background = pillBg(Color.rgb(24, 32, 58))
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
            setTextColor(Color.rgb(244, 246, 255))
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
            setTextColor(Color.rgb(244, 246, 255))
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
            Color.rgb(24, 32, 58), stateColor(PodLiveState.SCREEN),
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
                    setTextColor(Color.rgb(244, 246, 255))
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
                                Color.argb(89, 217, 70, 239)
                            } else {
                                Color.rgb(24, 32, 58)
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
                        "Iris is speaking..."
                    }
                    setTextColor(Color.rgb(244, 246, 255))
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
                    "Pause", Color.rgb(24, 32, 58),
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
                    toColor = stateColor(PodLiveState.IDLE)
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
                    "Pause", Color.rgb(24, 32, 58),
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
                "Screen Share on — green frame shows Iris can see"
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
 * The pod surface: near-black navy glass, state-tinted border, layered
 * liquid-plasma sine ribbons along the bottom (white-hot core → state
 * colour → transparent), same math as the Chat Hub Compose pod.
 * Quantized ~30fps invalidate loop only while attached.
 */
private class FlowPillView(context: Context) : FrameLayout(context) {
    var podMode: PodMode = PodMode.COMPACT
    var podPhase: PodVoicePhase = PodVoicePhase.LISTENING
    var liveState: PodLiveState = PodLiveState.IDLE
    var level: Float = 0f
    var glowIntensity: Float = 1f

    private val density = resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val path = Path()
    private var phase = 0f
    private var lastFrameMs = 0L

    // Colour cross-fade (~0.5s) between state colours.
    private var shownColor: Int = Color.rgb(47, 123, 255)
    private var fromColor: Int = shownColor
    private var colorStartMs: Long = 0L

    init {
        setWillNotDraw(false)
    }

    private fun stateArgb(state: PodLiveState): Int = when (state) {
        PodLiveState.IDLE -> Color.rgb(47, 123, 255)
        PodLiveState.LISTENING -> Color.rgb(0, 213, 232)
        PodLiveState.THINKING -> Color.rgb(217, 70, 239)
        PodLiveState.SPEAKING -> Color.rgb(245, 158, 11)
        PodLiveState.PAUSE -> Color.rgb(229, 231, 235)
        PodLiveState.SCREEN -> Color.rgb(34, 197, 94)
        PodLiveState.CAMERA -> Color.rgb(244, 63, 94)
    }

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val expanded = podIsExpanded(podMode)
        val radius = if (expanded) 32f * density else h / 2f

        val target = stateArgb(liveState)
        val now = System.currentTimeMillis()
        if (target != shownColor && colorStartMs == 0L) {
            fromColor = shownColor
            colorStartMs = now
        }
        if (colorStartMs > 0L) {
            val t = ((now - colorStartMs) / 1200f).coerceIn(0f, 1f)
            shownColor = blend(fromColor, target, t)
            if (t >= 1f) colorStartMs = 0L
        }

        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(242, 12, 19, 34),
                Color.argb(242, 8, 13, 26),
                Color.argb(242, 5, 8, 18),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, fillPaint)

        val strength = podGlowStrength(expanded, level, glowIntensity)
        val a = strength.coerceAtMost(1f)
        val band = ((if (expanded) 78f else 56f) * density).coerceAtMost(h)
        val ampBase = band * (0.42f + 0.38f * a) *
            (0.75f + 0.45f * level.coerceIn(0f, 1f))
        val steps = 56

        canvas.save()
        path.reset()
        path.addRoundRect(RectF(0f, 0f, w, h), radius, radius, Path.Direction.CW)
        canvas.clipPath(path)

        fun ribbon(ampScale: Float, phaseMul: Float, phaseOff: Float, alpha: Float) {
            val amp = ampBase * ampScale
            val baseY = h - band * 0.32f
            fun waveY(t: Float): Float {
                val pool = sin(t * PI).toFloat().coerceAtLeast(0f)
                val wave = sin(t * 2f * PI.toFloat() * 1.3f - phase * phaseMul + phaseOff) *
                    0.62f + sin(
                    t * 2f * PI.toFloat() * 2.6f - phase * phaseMul * 1.6f + phaseOff * 1.7f,
                ) * 0.38f
                return baseY - amp * (0.35f + 0.65f * pool) * (0.55f + 0.45f * wave)
            }
            path.reset()
            path.moveTo(0f, h)
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                path.lineTo(w * t, waveY(t))
            }
            path.lineTo(w, h)
            path.close()
            val mid = blend(shownColor, Color.WHITE, 0.45f)
            wavePaint.shader = LinearGradient(
                0f, baseY - amp, 0f, h,
                intArrayOf(
                    Color.argb((8 * alpha).toInt(), Color.red(shownColor),
                        Color.green(shownColor), Color.blue(shownColor)),
                    Color.argb((140 * alpha).toInt(), Color.red(shownColor),
                        Color.green(shownColor), Color.blue(shownColor)),
                    Color.argb((235 * alpha).toInt(), Color.red(mid),
                        Color.green(mid), Color.blue(mid)),
                    Color.argb((250 * alpha).toInt(), 255, 255, 255),
                ),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawPath(path, wavePaint)
            path.reset()
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                if (i == 0) path.moveTo(w * t, waveY(t)) else path.lineTo(w * t, waveY(t))
            }
            val crest = blend(shownColor, Color.WHITE, 0.6f)
            crestPaint.color = Color.argb(
                (190 * alpha).toInt(), Color.red(crest), Color.green(crest), Color.blue(crest),
            )
            crestPaint.strokeWidth = 2f
            canvas.drawPath(path, crestPaint)
        }
        ribbon(1.25f, 0.55f, 1.9f, 0.38f * a)
        ribbon(1.0f, 0.85f, 0.7f, 0.62f * a)
        ribbon(0.72f, 1.25f, 0f, 0.95f * a)
        // (Palette triples + exact wave formula live in the Chat Hub
        // Compose pod; overlay uses the same state colour morph.)

        if (liveState == PodLiveState.SPEAKING) {
            wavePaint.shader = LinearGradient(
                0f, 0f, w, 0f,
                intArrayOf(
                    Color.argb((41 * a).toInt(), 253, 230, 138),
                    Color.argb((46 * a).toInt(), 249, 115, 22),
                    Color.argb((41 * a).toInt(), 236, 72, 153),
                ),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawOval(RectF(w * 0.04f, h * 0.45f, w * 0.96f, h * 1.05f), wavePaint)
        }
        if (liveState == PodLiveState.PAUSE) {
            wavePaint.shader = null
            wavePaint.color = Color.argb(46, 255, 255, 255)
            canvas.drawRect(0f, 0f, w, h, wavePaint)
        }
        canvas.restore()

        // State-tinted border on top.
        crestPaint.shader = null
        crestPaint.color = Color.argb(
            140, Color.red(shownColor), Color.green(shownColor), Color.blue(shownColor),
        )
        crestPaint.strokeWidth = 1.2f * density
        canvas.drawRoundRect(
            0.6f, 0.6f, w - 0.6f, h - 0.6f, radius, radius, crestPaint,
        )

        if (now - lastFrameMs >= 33L) {
            lastFrameMs = now
            phase = (phase + 0.065f) % (2f * PI.toFloat())
        }
        postInvalidateDelayed(33L)
    }
}

/** ~17 waveform bars, centre tallest, real level, colour ramp across bars. */
private class PodWaveView(context: Context) : View(context) {
    var podPhase: PodVoicePhase = PodVoicePhase.LISTENING
    var fromColor: Int = Color.rgb(0, 213, 232)
    var midColor: Int? = null
    var toColor: Int = Color.rgb(47, 123, 255)
    var bars: Int = 17
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var tick = 0f
    private var lastFrameMs = 0L

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt(),
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val level = VoiceStatusRegistry.audioLevel.value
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
        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 33L) {
            lastFrameMs = now
            tick = (tick + 0.16f) % (2f * PI.toFloat())
        }
        postInvalidateDelayed(33L)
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
                Color.argb(128, 217, 70, 239),
                Color.argb(64, 124, 58, 237),
                Color.TRANSPARENT,
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = RadialGradient(
            cx, cy * 0.85f, r * 0.62f,
            intArrayOf(
                Color.rgb(245, 208, 254),
                Color.rgb(217, 70, 239),
                Color.rgb(88, 28, 135),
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

/** Minimized restore orb: 64dp blue gradient, pink/cyan halo, Iris mark. */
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
        // Pink/cyan halo.
        val a = (0.35f + 0.4f * sin(pulse) + level.coerceIn(0f, 1f) * 0.4f)
            .coerceIn(0.1f, 1f)
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            c, h / 2f, r,
            intArrayOf(
                Color.argb((120 * a).toInt(), 236, 72, 153),
                Color.argb((80 * a).toInt(), 0, 213, 232),
                Color.TRANSPARENT,
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(c, h / 2f, r, paint)
        paint.shader = RadialGradient(
            c, h * 0.38f, r * 0.84f,
            intArrayOf(
                Color.rgb(125, 211, 252),
                Color.rgb(47, 123, 255),
                Color.rgb(11, 30, 75),
            ),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(c, h / 2f, r * 0.84f, paint)
        paint.shader = null
        // Iris eye mark: ring + pupil.
        paint.style = Paint.Style.STROKE
        paint.color = Color.WHITE
        paint.strokeWidth = 2.6f
        canvas.drawCircle(c, h / 2f, r * 0.36f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(c, h / 2f, r * 0.13f, paint)
        val now = System.currentTimeMillis()
        if (now - lastFrameMs >= 50L) {
            lastFrameMs = now
            pulse = (pulse + 0.12f) % (2f * PI.toFloat())
        }
        postInvalidateDelayed(50L)
    }
}
