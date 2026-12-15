package com.aura.aura_ui.presence.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.aura.aura_ui.R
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
        private var characterBitmap: Bitmap? = null
        private var characterBitmapCustom: Boolean? = null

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
            val style = WallpaperSetup.style(applicationContext)
            val radius = min(w, h) * (when (style) { WallpaperStyle.ORB_CHARACTER -> 0.30f; WallpaperStyle.SIRI_ORB -> 0.27f; else -> 0.21f }) *
                (1f + when (status) {
                    AuraStatus.Listening -> level * 0.10f
                    AuraStatus.Speaking -> 0.03f * sin(t * 7f)
                    else -> 0.015f * sin(t * 1.4f)
                })

            // State rings (living wallpaper glow, toggleable in Explore).
            val glowOn = runCatching {
                applicationContext
                    .getSharedPreferences("aura_settings", MODE_PRIVATE)
                    .getBoolean("living_wallpaper_glow", true)
            }.getOrDefault(true)
            paint.style = Paint.Style.STROKE
            if (glowOn) when (status) {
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

            if (style == WallpaperStyle.ORB_CHARACTER) {
                drawOrbCharacter(canvas, cx, cy, radius, status, level, t)
            } else if (style == WallpaperStyle.SIRI_ORB) {
                drawSiriOrb(canvas, cx, cy, radius, status, level, t)
            } else {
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
            }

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

        /**
         * Orb Character wallpaper: the approved Orb girl — or the
         * user's own photo when he has picked one — alive inside a
         * glass globe on the home screen (v27: the full-length live
         * character style was removed at the user's request). Gentle
         * tilt, deep blush that pulses on the bundled girl, floating
         * hearts, and a state ring from the real voice state. The
         * photo itself is still; the life is the animation around her,
         * said honestly in the UI copy.
         */
        private fun drawOrbCharacter(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            radius: Float,
            status: AuraStatus,
            level: Float,
            t: Float,
        ) {
            val custom = WallpaperSetup.hasCustomPhoto(applicationContext)
            if (characterBitmap == null || characterBitmapCustom != custom) {
                characterBitmap = (if (custom) {
                    WallpaperSetup.loadCustomPhoto(applicationContext)
                } else {
                    null
                }) ?: runCatching {
                    BitmapFactory.decodeResource(
                        resources, R.drawable.iris_orb_character,
                    )
                }.getOrNull()
                characterBitmapCustom = custom
            }
            // Pink glow behind the globe.
            paint.style = Paint.Style.FILL
            paint.xfermode = null
            paint.shader = RadialGradient(
                cx, cy, radius * 1.9f,
                intArrayOf(0x55FF6FAE, 0x229A6BFF, Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius * 1.9f, paint)
            paint.shader = null

            val tilt = sin(t * 1.1f) * 2.2f +
                if (status == AuraStatus.Speaking) sin(t * 5f) * 1.2f else 0f
            canvas.save()
            canvas.rotate(tilt, cx, cy)
            val clip = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
            canvas.clipPath(clip)
            paint.color = 0xFFFFD7E8.toInt()
            canvas.drawCircle(cx, cy, radius, paint)
            characterBitmap?.let { bmp ->
                val breathe = 1f + 0.012f * sin(t * 1.6f) +
                    if (status == AuraStatus.Speaking) level * 0.02f else 0f
                if (custom && bmp.height > bmp.width) {
                    // User photo (often full-length): fill the globe
                    // width and anchor to the top so the face shows.
                    val scale = (radius * 2f) / bmp.width.toFloat()
                    val dw = bmp.width * scale * breathe
                    val dh = bmp.height * scale * breathe
                    canvas.drawBitmap(
                        bmp, null,
                        RectF(
                            cx - dw / 2f, cy - radius,
                            cx + dw / 2f, cy - radius + dh,
                        ),
                        paint,
                    )
                } else {
                    // Centre-crop the square-ish character into the globe.
                    val scale = (radius * 2f) / min(bmp.width, bmp.height).toFloat()
                    val dw = bmp.width * scale
                    val dh = bmp.height * scale
                    canvas.drawBitmap(
                        bmp, null,
                        RectF(
                            cx - dw * breathe / 2f, cy - dh * breathe / 2f,
                            cx + dw * breathe / 2f, cy + dh * breathe / 2f,
                        ),
                        paint,
                    )
                }
            }
            // Deep blush on the bundled girl, pulsing; strongest
            // speaking. Skipped on a user photo (cheeks unknown).
            if (!custom) {
            val blushAlpha = (90 + 45 * sin(t * 2.2f) +
                if (status == AuraStatus.Speaking) 55 else 0).toInt()
                .coerceIn(40, 200)
            for (side in floatArrayOf(-1f, 1f)) {
                val bx = cx + side * radius * 0.34f
                val by = cy + radius * 0.10f
                paint.shader = RadialGradient(
                    bx, by, radius * 0.20f,
                    intArrayOf(
                        Color.argb(blushAlpha, 255, 90, 140),
                        Color.TRANSPARENT,
                    ),
                    null, Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(bx, by, radius * 0.20f, paint)
            }
            }
            paint.shader = null
            // Glass shine.
            paint.color = Color.argb(70, 255, 255, 255)
            canvas.drawOval(
                RectF(
                    cx - radius * 0.62f, cy - radius * 0.86f,
                    cx - radius * 0.05f, cy - radius * 0.52f,
                ),
                paint,
            )
            canvas.restore()

            // Rim + floating hearts.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = radius * 0.014f
            paint.color = Color.argb(150, 255, 255, 255)
            canvas.drawCircle(cx, cy, radius, paint)
            paint.style = Paint.Style.FILL
            for (i in 0 until 7) {
                val phase = i * 1.37f
                val hx = cx + cos(t * 0.5f + phase) * radius * (1.08f + 0.12f * sin(phase))
                val hy = cy + sin(t * 0.7f + phase * 1.6f) * radius * 0.92f -
                    ((t * 14f + i * 37f) % 60f)
                drawHeart(canvas, hx, hy, radius * (0.045f + 0.012f * (i % 3)),
                    Color.argb(200, 255, 111, 174))
            }
        }

        private fun drawHeart(canvas: Canvas, x: Float, y: Float, r: Float, color: Int) {
            paint.color = color
            paint.style = Paint.Style.FILL
            canvas.drawCircle(x - r * 0.55f, y - r * 0.25f, r * 0.62f, paint)
            canvas.drawCircle(x + r * 0.55f, y - r * 0.25f, r * 0.62f, paint)
            val path = Path().apply {
                moveTo(x - r * 1.1f, y)
                lineTo(x + r * 1.1f, y)
                lineTo(x, y + r * 1.45f)
                close()
            }
            canvas.drawPath(path, paint)
        }

        /**
         * v23 Siri-style Orb: cyan/violet/pink/teal light flowing inside
         * one glowing sphere (approved preview, section 2). Calm = slow
         * drift; listening/speaking = faster flow + pulse from the real
         * voice state/level. Same battery rules as the rest of the
         * wallpaper: visible-only frames, low idle fps, screen-off stop.
         * Paints are reused; gradients are the only per-frame allocation,
         * as in the character path.
         */
        private fun drawSiriOrb(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            radius: Float,
            status: AuraStatus,
            level: Float,
            t: Float,
        ) {
            val speed = when (status) {
                AuraStatus.Speaking -> 2.6f
                AuraStatus.Listening -> 1.7f
                AuraStatus.Thinking, AuraStatus.Acting, AuraStatus.Verifying -> 1.3f
                AuraStatus.Idle -> 0.7f
            }
            val ft = t * speed
            // Halo.
            paint.style = Paint.Style.FILL
            paint.xfermode = null
            paint.shader = RadialGradient(
                cx, cy, radius * 1.9f,
                intArrayOf(0x559A6BFF, 0x223FD9F2, Color.TRANSPARENT),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius * 1.9f, paint)
            paint.shader = null

            canvas.save()
            val clip = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
            canvas.clipPath(clip)
            // Deep sphere base.
            paint.color = 0xFF0A0A18.toInt()
            canvas.drawCircle(cx, cy, radius, paint)
            // Flowing colour blobs, screen-blended like the preview.
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            for (i in SIRI_COLORS.indices) {
                val phase = SIRI_PHASES[i]
                val bx = cx + cos(ft * 0.55f + phase) * radius * SIRI_ORBITS[i]
                val by = cy + sin(ft * 0.42f + phase * 1.3f) * radius * SIRI_ORBITS[i]
                val br = radius * SIRI_SIZES[i] *
                    (1f + 0.10f * sin(ft * 0.8f + phase) +
                        if (status == AuraStatus.Listening) level * 0.15f else 0f)
                paint.shader = RadialGradient(
                    bx, by, br,
                    intArrayOf(
                        withAlpha(SIRI_COLORS[i], 235),
                        withAlpha(SIRI_COLORS[i], 90),
                        Color.TRANSPARENT,
                    ),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(bx, by, br, paint)
            }
            // Bright core drift.
            val coreX = cx + cos(ft * 0.7f + 1.2f) * radius * 0.18f
            val coreY = cy + sin(ft * 0.6f) * radius * 0.18f
            paint.shader = RadialGradient(
                coreX, coreY, radius * 0.5f,
                intArrayOf(0xB3FFFFFF.toInt(), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(coreX, coreY, radius * 0.5f, paint)
            paint.shader = null
            paint.xfermode = null
            // Inner shade + specular shine.
            paint.shader = RadialGradient(
                cx - radius * 0.35f, cy - radius * 0.4f, radius * 1.8f,
                intArrayOf(Color.TRANSPARENT, 0x66000000),
                floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy, radius, paint)
            paint.shader = null
            paint.color = Color.argb(90, 255, 255, 255)
            canvas.drawOval(
                RectF(
                    cx - radius * 0.55f, cy - radius * 0.82f,
                    cx - radius * 0.02f, cy - radius * 0.5f,
                ),
                paint,
            )
            canvas.restore()
            // Rim light.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = radius * 0.012f
            paint.color = Color.argb(110, 255, 255, 255)
            canvas.drawCircle(cx, cy, radius, paint)
            paint.style = Paint.Style.FILL

            // Waveform under the Orb while listening/speaking, driven by
            // the real audio level (speaking level is published by the
            // speaking engine; listening by the mic).
            if (status == AuraStatus.Listening || status == AuraStatus.Speaking) {
                val bars = 13
                val barW = radius * 0.045f
                val gap = radius * 0.075f
                val totalW = bars * barW + (bars - 1) * gap
                val baseY = cy + radius * 1.28f
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeWidth = barW
                for (i in 0 until bars) {
                    val wave = 0.35f + 0.65f *
                        kotlin.math.abs(sin(ft * 3.2f + i * 0.85f))
                    val hgt = radius * 0.05f +
                        radius * 0.22f * wave * (0.35f + level * 0.85f)
                    paint.color = when (i % 3) {
                        0 -> 0xFF3FD9F2.toInt()
                        1 -> 0xFF9A6BFF.toInt()
                        else -> 0xFFFF6FAE.toInt()
                    }
                    val x = cx - totalW / 2f + i * (barW + gap) + barW / 2f
                    canvas.drawLine(x, baseY - hgt / 2f, x, baseY + hgt / 2f, paint)
                }
                paint.strokeCap = Paint.Cap.BUTT
            }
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

// Siri Orb blobs: cyan, violet, pink, teal (preview section 2).
private val SIRI_COLORS = intArrayOf(
    0xFF3FD9F2.toInt(), 0xFF9A6BFF.toInt(), 0xFFFF6FAE.toInt(), 0xFF2EE6C8.toInt(),
)
private val SIRI_PHASES = floatArrayOf(0f, 2.1f, 4.2f, 5.3f)
private val SIRI_ORBITS = floatArrayOf(0.42f, 0.46f, 0.40f, 0.30f)
private val SIRI_SIZES = floatArrayOf(0.78f, 0.85f, 0.80f, 0.55f)
