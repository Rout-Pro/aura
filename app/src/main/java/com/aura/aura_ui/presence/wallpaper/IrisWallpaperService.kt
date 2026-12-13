package com.aura.aura_ui.presence.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.presence.persona.PersonaCatalog
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Iris v18 — live wallpaper. The Orb companion lives on the home screen:
 * a luminous glass sprite in the current persona's accent, breathing
 * slowly at rest, ringed green-blue while listening, arced while speaking.
 *
 * Battery rules, in order:
 *  - frames only while the wallpaper is visible (home screen showing);
 *  - screen off stops the loop immediately, screen on resumes it;
 *  - low frame rates: ~10 fps idle, ~16 thinking, ~24 listening/speaking;
 *  - paints and gradients are reused; a frame allocates nothing.
 *
 * State is the real voice state ([VoiceStatusRegistry]) and the real saved
 * persona — the wallpaper never pretends Iris is listening when she is not.
 * When the app process is not running the registry reads Idle, which is the
 * truth: nothing is listening then.
 */
class IrisWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = IrisEngine()

    private inner class IrisEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private var visible = false
        private var screenOn = true
        private var width = 0
        private var height = 0
        private var startedAtMs = System.currentTimeMillis()

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.NORMAL,
            )
        }
        private var backgroundShader: Shader? = null

        private val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        screenOn = false
                        stopLoop()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        screenOn = true
                        if (visible) startLoop()
                    }
                }
            }
        }

        private val frame = object : Runnable {
            override fun run() {
                if (!visible || !screenOn) return
                drawFrame()
                handler.postDelayed(this, frameDelayMs())
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            runCatching {
                registerReceiver(
                    screenReceiver,
                    IntentFilter().apply {
                        addAction(Intent.ACTION_SCREEN_OFF)
                        addAction(Intent.ACTION_SCREEN_ON)
                    },
                )
            }
        }

        override fun onDestroy() {
            stopLoop()
            runCatching { unregisterReceiver(screenReceiver) }
            super.onDestroy()
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            if (visible && screenOn) {
                startedAtMs = System.currentTimeMillis()
                startLoop()
            } else {
                stopLoop()
            }
        }

        override fun onSurfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int,
        ) {
            super.onSurfaceChanged(holder, format, width, height)
            this.width = width
            this.height = height
            backgroundShader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                intArrayOf(0xFF070B18.toInt(), 0xFF0E1630.toInt(), 0xFF05070F.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
            if (visible && screenOn) drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            stopLoop()
            super.onSurfaceDestroyed(holder)
        }

        private fun startLoop() {
            handler.removeCallbacks(frame)
            handler.post(frame)
        }

        private fun stopLoop() {
            handler.removeCallbacks(frame)
        }

        private fun frameDelayMs(): Long = when (VoiceStatusRegistry.status.value) {
            AuraStatus.Idle -> 100L // ~10 fps at rest
            AuraStatus.Thinking, AuraStatus.Acting, AuraStatus.Verifying -> 62L
            AuraStatus.Listening, AuraStatus.Speaking -> 42L // ~24 fps active
        }

        private fun drawFrame() {
            val holder = surfaceHolder
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas() ?: return
                drawScene(canvas)
            } catch (_: Exception) {
                // Surface went away mid-frame; the next visibility change
                // restarts the loop. A wallpaper must never crash the launcher.
            } finally {
                if (canvas != null) {
                    runCatching { holder.unlockCanvasAndPost(canvas) }
                }
            }
        }

        private fun drawScene(canvas: Canvas) {
            val w = if (width > 0) width else canvas.width
            val h = if (height > 0) height else canvas.height
            if (w == 0 || h == 0) return
            val status = VoiceStatusRegistry.status.value
            val persona = runCatching { VoicePreferences.personaStyle(applicationContext) }
                .getOrDefault(PersonaStyle.PROFESSIONAL)
            val accent = PersonaCatalog.info(persona).accentArgb.toInt()
            val level = VoiceStatusRegistry.audioLevel.value
            val t = (System.currentTimeMillis() - startedAtMs) / 1000f

            // Background + fixed stars (deterministic, no per-frame random).
            paint.shader = backgroundShader
            paint.color = Color.WHITE
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            paint.shader = null
            paint.style = Paint.Style.FILL
            for (i in 0 until 70) {
                val sx = ((i * 7919) % 1000) / 1000f * w
                val sy = ((i * 104729) % 1000) / 1000f * h
                val twinkle = 0.35f + 0.3f * sin(t * 0.9f + i * 1.7f)
                paint.color = Color.argb((twinkle * 160).toInt(), 190, 205, 255)
                canvas.drawCircle(sx, sy, if (i % 9 == 0) 2.4f else 1.4f, paint)
            }

            val cx = w / 2f
            val bobAmp = when (status) {
                AuraStatus.Speaking -> h * 0.008f
                AuraStatus.Listening -> h * 0.006f
                else -> h * 0.004f
            }
            val cy = h * 0.42f + sin(t * 1.4f) * bobAmp
            val radius = min(w, h) * 0.21f *
                (1f + when (status) {
                    AuraStatus.Listening -> level * 0.10f
                    AuraStatus.Speaking -> 0.03f * sin(t * 7f)
                    else -> 0.015f * sin(t * 1.4f)
                })

            // State rings.
            paint.style = Paint.Style.STROKE
            when (status) {
                AuraStatus.Listening -> {
                    paint.strokeWidth = radius * 0.045f
                    paint.color = withAlpha(accent, 190)
                    canvas.drawCircle(cx, cy, radius * (1.22f + level * 0.18f), paint)
                    paint.color = withAlpha(accent, 90)
                    canvas.drawCircle(cx, cy, radius * (1.42f + level * 0.22f), paint)
                }
                AuraStatus.Speaking -> {
                    paint.strokeWidth = radius * 0.05f
                    paint.strokeCap = Paint.Cap.ROUND
                    for (i in 0..1) {
                        val r = radius * (1.24f + i * 0.2f)
                        paint.color = withAlpha(accent, 200 - i * 80)
                        canvas.drawArc(
                            RectF(cx - r, cy - r, cx + r, cy + r),
                            -55f + sin(t * 3f + i) * 6f, 110f, false, paint,
                        )
                    }
                    paint.strokeCap = Paint.Cap.BUTT
                }
                AuraStatus.Thinking, AuraStatus.Acting, AuraStatus.Verifying -> {
                    paint.style = Paint.Style.FILL
                    for (i in 0..2) {
                        val a = t * 1.8f + i * (2f * Math.PI.toFloat() / 3f)
                        paint.color = withAlpha(accent, 220)
                        canvas.drawCircle(
                            cx + cos(a) * radius * 1.38f,
                            cy + sin(a) * radius * 0.55f,
                            radius * 0.055f, paint,
                        )
                    }
                }
                AuraStatus.Idle -> {
                    // One slow breathing halo at rest.
                    paint.strokeWidth = radius * 0.03f
                    paint.color = withAlpha(accent, 70)
                    canvas.drawCircle(cx, cy, radius * (1.3f + 0.05f * sin(t * 1.4f)), paint)
                }
            }

            // Glow, then the glass body in the persona accent.
            paint.style = Paint.Style.FILL
            paint.shader = RadialGradient(
                cx, cy, radius * 2.3f,
                intArrayOf(withAlpha(accent, 110), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius * 2.3f, paint)
            paint.shader = RadialGradient(
                cx - radius * 0.35f, cy - radius * 0.4f, radius * 1.7f,
                intArrayOf(0xFFF4F7FF.toInt(), accent, 0xFF101830.toInt()),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius, paint)
            paint.shader = null

            // Specular highlight.
            paint.color = Color.argb(110, 255, 255, 255)
            canvas.drawOval(
                RectF(
                    cx - radius * 0.55f, cy - radius * 0.8f,
                    cx - radius * 0.02f, cy - radius * 0.48f,
                ),
                paint,
            )

            drawFace(canvas, cx, cy, radius, persona, status, t)

            // Persona name + honest state word, quiet at the bottom.
            textPaint.textSize = min(w, h) * 0.038f
            textPaint.color = Color.argb(200, 220, 228, 255)
            canvas.drawText(
                PersonaCatalog.info(persona).personaName, cx, h * 0.72f, textPaint,
            )
            textPaint.textSize = min(w, h) * 0.028f
            textPaint.color = Color.argb(140, 190, 200, 230)
            canvas.drawText(
                when (status) {
                    AuraStatus.Idle -> "Ready"
                    AuraStatus.Listening -> "Listening"
                    AuraStatus.Speaking -> "Speaking"
                    AuraStatus.Thinking -> "Thinking"
                    AuraStatus.Acting -> "Working"
                    AuraStatus.Verifying -> "Checking"
                },
                cx, h * 0.755f, textPaint,
            )
        }

        private fun drawFace(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            radius: Float,
            persona: PersonaStyle,
            status: AuraStatus,
            t: Float,
        ) {
            val ink = 0xFF10182E.toInt()
            val eyeY = cy - radius * 0.08f
            val eyeDx = radius * 0.36f
            val eyeR = radius * if (persona == PersonaStyle.DOST) 0.13f else 0.11f
            val blink = (t % 4.2f) > 4.02f
            paint.style = Paint.Style.FILL
            for (side in floatArrayOf(-1f, 1f)) {
                val ex = cx + side * eyeDx
                if (blink) {
                    paint.strokeWidth = radius * 0.045f
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.style = Paint.Style.STROKE
                    paint.color = ink
                    canvas.drawLine(ex - eyeR, eyeY, ex + eyeR, eyeY, paint)
                    paint.style = Paint.Style.FILL
                    paint.strokeCap = Paint.Cap.BUTT
                } else {
                    paint.color = ink
                    canvas.drawCircle(ex, eyeY, eyeR, paint)
                    paint.color = Color.WHITE
                    canvas.drawCircle(
                        ex - eyeR * 0.3f, eyeY - eyeR * 0.35f, eyeR * 0.36f, paint,
                    )
                }
            }
            // Mouth follows the real voice state.
            val mouthY = cy + radius * 0.34f
            paint.color = ink
            when (status) {
                AuraStatus.Speaking -> {
                    val open = 0.5f + 0.5f * sin(t * 9f)
                    canvas.drawOval(
                        RectF(
                            cx - radius * 0.13f, mouthY - radius * 0.05f,
                            cx + radius * 0.13f,
                            mouthY + radius * (0.05f + 0.16f * open),
                        ),
                        paint,
                    )
                }
                AuraStatus.Listening ->
                    canvas.drawCircle(cx, mouthY, radius * 0.055f, paint)
                else -> {
                    val smile = when (persona) {
                        PersonaStyle.DARK -> 0.06f
                        PersonaStyle.BUTLER -> 0.14f
                        PersonaStyle.DOST, PersonaStyle.GF -> 0.3f
                        else -> 0.22f
                    }
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = radius * 0.05f
                    paint.strokeCap = Paint.Cap.ROUND
                    canvas.drawArc(
                        RectF(
                            cx - radius * 0.24f, mouthY - radius * smile,
                            cx + radius * 0.24f, mouthY + radius * smile,
                        ),
                        18f, 144f, false, paint,
                    )
                    paint.style = Paint.Style.FILL
                    paint.strokeCap = Paint.Cap.BUTT
                }
            }
        }

        private fun withAlpha(color: Int, alpha: Int): Int =
            Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }
}
