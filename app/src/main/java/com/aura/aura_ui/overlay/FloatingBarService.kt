package com.aura.aura_ui.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.aura.aura_ui.MainActivity
import com.aura.aura_ui.voice.RomanticNiNiSound
import kotlin.math.abs

// ============================================================================
// FLOATING BAR (v28) — a small draggable frosted bar over other apps.
// Mic opens Iris to talk, Open brings Iris forward, Mute silences
// reaction sounds, ✕ hides the bar. Position is remembered. The bar
// steps aside during calls. It never touches Edge Light or the Orb.
// Overlay permission is requested through the exact system settings
// page from Explore; without it the service simply does not start.
// ============================================================================

class FloatingBarService : Service() {

    private var windowManager: WindowManager? = null
    private var barView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private val handler = Handler(Looper.getMainLooper())
    private val callCheck = object : Runnable {
        override fun run() {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val inCall = audio?.mode == AudioManager.MODE_IN_CALL ||
                audio?.mode == AudioManager.MODE_IN_COMMUNICATION
            barView?.visibility = if (inCall) View.GONE else View.VISIBLE
            handler.postDelayed(this, 2_000L)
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
        handler.removeCallbacks(callCheck)
        barView?.let { view -> runCatching { windowManager?.removeView(view) } }
        barView = null
        super.onDestroy()
    }

    private fun showBar() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val density = resources.displayMetrics.density

        fun pillButton(label: String, onTap: () -> Unit): TextView =
            TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 15f
                gravity = Gravity.CENTER
                val padH = (14 * density).toInt()
                val padV = (9 * density).toInt()
                setPadding(padH, padV, padH, padV)
                setOnClickListener { onTap() }
            }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = 28 * density
                setColor(Color.argb(205, 18, 20, 30))
                setStroke((1 * density).toInt(), Color.argb(90, 255, 255, 255))
            }
            val pad = (6 * density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        bar.addView(pillButton("🎤") { openIris() })
        bar.addView(pillButton("Iris") { openIris() })
        bar.addView(pillButton("Mute") {
            RomanticNiNiSound.muted = true
            RomanticNiNiSound.cancelPending()
        })
        bar.addView(pillButton("✕") { stopSelf() })

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(KEY_X, (16 * density).toInt())
            y = prefs.getInt(KEY_Y, (140 * density).toInt())
        }
        params = layoutParams

        // Drag anywhere on the bar background; taps on buttons still work
        // because a drag needs real movement before it consumes.
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        bar.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = layoutParams.x
                    startY = layoutParams.y
                    dragging = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) dragging = true
                    if (dragging) {
                        layoutParams.x = startX + dx.toInt()
                        layoutParams.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(bar, layoutParams) }
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        prefs.edit()
                            .putInt(KEY_X, layoutParams.x)
                            .putInt(KEY_Y, layoutParams.y)
                            .apply()
                    }
                    dragging
                }
                else -> false
            }
        }

        wm.addView(bar, layoutParams)
        barView = bar
        handler.post(callCheck)
    }

    private fun openIris() {
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                ),
            )
        }
    }

    companion object {
        private const val PREFS = "aura_settings"
        private const val KEY_X = "floating_bar_x"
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
