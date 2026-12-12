package com.aura.aura_ui.sms

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.AlarmClock
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telephony.TelephonyManager
import android.util.Log
import android.view.KeyEvent
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.services.keepawake.ScreenWakeActivity
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Executes the SMS commands sent from the whitelisted owner number.
 *
 * The caller (RemoteSmsPipeline) has already checked that the sender is the
 * owner, so this class only parses and runs. Nothing here captures camera,
 * screen or location; the command set is lost-phone helpers (ring, banner,
 * torch), simple device controls, and accessibility gestures.
 *
 * Every command runs inside try/catch and replies honestly: a failure says
 * why instead of pretending success.
 */
object RemoteCommandProcessor {

    private const val TAG = "RemoteCommands"
    private const val MAX_COMMANDS_PER_MINUTE = 20
    private const val REPLY_SINK_FALLBACK_MS = 60_000L
    private const val MAX_LIST_REPLY_CHARS = 1200

    private const val BANNER_CHANNEL_ID = "remote_sms_banner"
    private const val BANNER_NOTIFICATION_ID = 4711
    private const val NOTE_NOTIFICATION_ID = 4712
    private const val KEY_NOTES = "owner_notes"
    private const val MAX_NOTES_KEPT = 20
    private const val MAX_SAY_CHARS = 300

    private val COMMANDS = setOf(
        // original set
        "SEND", "STATUS", "FORWARD", "LIST", "PING", "HELP",
        // lost-phone
        "RING", "BANNER", "BATTERY", "BLINK", "FLASHLIGHT",
        // control
        "SILENT", "NORMAL", "VOLUME+", "VOLUME-", "OPEN",
        "BACK", "RECENT", "SCROLL", "SWIPE", "TAP", "DOUBLE",
        // info / misc
        "TIME", "STORAGE", "NET", "VIBRATE",
        // navigation / screen
        "HOME", "NOTIFICATIONS", "QUICKSETTINGS", "LOCK", "WAKE",
        // voice / clock / call
        "SAY", "ALARM", "TIMER", "CALLBACK",
        // device control
        "BRIGHTNESS", "DND", "MUSIC",
        // open / save
        "YOUTUBE", "SEARCH", "NOTE",
        // more info
        "APPS", "UPTIME", "CHARGING", "SIM"
    )

    /** Long-running effects (ring, blink) run here so the SMS pipeline never blocks. */
    private val effectExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "remote-sms-effects").apply { isDaemon = true }
    }
    private val ringing = AtomicBoolean(false)
    private val blinking = AtomicBoolean(false)

    @Volatile
    private var torchOn = false

    @Volatile
    private var torchCallbackRegistered = false

    fun looksLikeCommand(body: String): Boolean {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return false
        val first = trimmed.split(Regex("\\s+"), 2)[0].uppercase(Locale.US)
        return first in COMMANDS
    }

    /**
     * Reply routing for non-SMS channels (Telegram). The sink overload below
     * sets the sink for the calling thread plus a short-lived fallback,
     * because a few commands reply asynchronously (RING/BLINK on the effect
     * thread, SAY via a main-thread Handler). A plain SMS handle() clears the
     * fallback first, so SMS replies always go by SMS. Worst case in a race
     * (Telegram SAY, then an SMS command seconds later) the late reply
     * arrives by SMS instead — it still reaches only the owner.
     */
    private val replySinkLocal = ThreadLocal<(String) -> Unit>()

    @Volatile
    private var replySinkFallback: ((String) -> Unit)? = null

    @Volatile
    private var replySinkFallbackUntilMs = 0L

    /** SMS entry point: replies go back by SMS to the owner number. */
    fun handle(context: Context, body: String) {
        replySinkFallback = null
        handleInternal(context, body)
    }

    /**
     * Same commands, reply delivered to [replySink] instead of by SMS.
     * The caller must already have authenticated the sender (owner number
     * for SMS, saved chat id for Telegram) — this class does not re-check.
     * Rate limiting is shared with the SMS channel.
     */
    fun handle(context: Context, body: String, replySink: (String) -> Unit) {
        replySinkLocal.set(replySink)
        replySinkFallback = replySink
        replySinkFallbackUntilMs = System.currentTimeMillis() + REPLY_SINK_FALLBACK_MS
        try {
            handleInternal(context, body)
        } finally {
            replySinkLocal.remove()
        }
    }

    private fun handleInternal(context: Context, body: String) {
        val trimmed = body.trim()
        val pieces = trimmed.split(Regex("\\s+"), 2)
        val command = pieces[0].uppercase(Locale.US)
        val rest = if (pieces.size > 1) pieces[1].trim() else ""

        if (rateLimited()) {
            Log.w(TAG, "rate limited, ignoring $command")
            reply(context, "Too many commands. Wait a minute.")
            return
        }
        Log.i(TAG, "running $command")

        try {
            when (command) {
                "SEND" -> handleSend(context, rest)
                "STATUS" -> reply(context, statusText(context))
                "FORWARD" -> handleForward(context, rest)
                "LIST" -> handleList(context, rest)
                "PING" -> reply(context, "pong ${timeText(System.currentTimeMillis())}")
                "HELP" -> reply(context, helpText())
                "RING" -> handleRing(context, rest)
                "BANNER" -> handleBanner(context, rest)
                "BATTERY" -> reply(context, "Battery: ${batteryText(context)}")
                "BLINK" -> handleBlink(context, rest)
                "FLASHLIGHT" -> handleFlashlight(context, rest)
                "SILENT" -> handleRingerMode(context, silent = true)
                "NORMAL" -> handleRingerMode(context, silent = false)
                "VOLUME+" -> handleVolume(context, up = true)
                "VOLUME-" -> handleVolume(context, up = false)
                "OPEN" -> handleOpen(context, rest)
                "BACK" -> handleGlobalAction(context, "BACK")
                "RECENT" -> handleGlobalAction(context, "RECENT")
                "SCROLL" -> handleScroll(context)
                "SWIPE" -> handleSwipe(context, rest)
                "TAP" -> handleTap(context, doubleTap = false)
                "DOUBLE" -> handleDoubleTap(context, rest)
                "TIME" -> reply(context, "Time: ${fullTimeText()}")
                "STORAGE" -> reply(context, storageText())
                "NET" -> reply(context, "Network: ${networkText(context)}")
                "VIBRATE" -> handleVibrate(context, rest)
                "HOME" -> handleGlobalAction(context, "HOME")
                "NOTIFICATIONS" -> handleGlobalAction(context, "NOTIFICATIONS")
                "QUICKSETTINGS" -> handleGlobalAction(context, "QUICKSETTINGS")
                "LOCK" -> handleLock(context)
                "WAKE" -> handleWake(context)
                "SAY" -> handleSay(context, rest)
                "ALARM" -> handleAlarm(context, rest)
                "TIMER" -> handleTimer(context, rest)
                "CALLBACK" -> handleCallback(context)
                "BRIGHTNESS" -> handleBrightness(context, rest)
                "DND" -> handleDnd(context, rest)
                "MUSIC" -> handleMusic(context, rest)
                "YOUTUBE" -> handleYoutube(context, rest)
                "SEARCH" -> handleSearch(context, rest)
                "NOTE" -> handleNote(context, rest)
                "APPS" -> handleApps(context)
                "UPTIME" -> reply(context, uptimeText())
                "CHARGING" -> reply(context, chargingText(context))
                "SIM" -> reply(context, simText(context))
                else -> reply(context, helpText())
            }
        } catch (t: Throwable) {
            Log.e(TAG, "command $command failed", t)
            reply(context, "$command failed: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    // ------------------------------------------------------- original commands

    private fun handleSend(context: Context, rest: String) {
        val sep = rest.indexOf('|')
        if (sep <= 0 || sep >= rest.length - 1) {
            reply(context, "Format: SEND 9876543210|your message")
            return
        }
        val number = rest.substring(0, sep).trim()
        val text = rest.substring(sep + 1).trim()
        if (!SmsNumbers.looksLikePhone(number)) {
            reply(context, "That does not look like a phone number: $number")
            return
        }
        val result = SmsSender.send(context, number, text)
        if (result.success) {
            reply(context, "Sending to $number (${result.parts} part(s))")
        } else {
            reply(context, "Send failed: ${result.message}")
        }
    }

    private fun handleForward(context: Context, rest: String) {
        when (rest.uppercase(Locale.US)) {
            "ON", "1", "TRUE", "YES" -> {
                SmsConfig.forwardingEnabled = true
                reply(context, "Forwarding ON")
            }
            "OFF", "0", "FALSE", "NO" -> {
                SmsConfig.forwardingEnabled = false
                reply(context, "Forwarding OFF")
            }
            else -> reply(context, "Format: FORWARD ON or FORWARD OFF")
        }
    }

    private fun handleList(context: Context, rest: String) {
        val count = (rest.trim().toIntOrNull() ?: 5).coerceIn(1, 20)
        val records = SmsStore.recent(count)
        if (records.isEmpty()) {
            reply(context, "No SMS stored yet.")
            return
        }
        val sb = StringBuilder("Last ${records.size} SMS:\n")
        for ((index, record) in records.withIndex()) {
            val arrow = if (record.incoming) "<-" else "->"
            val who = if (record.incoming) record.address else "me"
            val body = record.body.replace("\n", " ").trim()
            val short = if (body.length > 70) body.take(70) + "..." else body
            sb.append(index + 1).append(". ").append(arrow).append(' ').append(who)
                .append(" [").append(timeText(record.timestamp)).append("] ")
                .append(short).append('\n')
            if (sb.length > MAX_LIST_REPLY_CHARS) break
        }
        reply(context, sb.toString().trim())
    }

    // ------------------------------------------------------ lost-phone commands

    /**
     * Rings at full volume for [seconds] (default 30, cap 120), then restores
     * the previous ringer mode and volumes. Plays through the alarm stream so
     * a silent/vibrate ringer does not swallow it; total-silence DND can still
     * block it, which the reply cannot detect — it only claims what it did.
     */
    private fun handleRing(context: Context, rest: String) {
        val seconds = (rest.trim().toIntOrNull() ?: 30).coerceIn(1, 120)
        if (!ringing.compareAndSet(false, true)) {
            reply(context, "Already ringing.")
            return
        }
        val app = context.applicationContext
        effectExecutor.execute {
            var ringtone: Ringtone? = null
            var audio: AudioManager? = null
            var oldMode = AudioManager.RINGER_MODE_NORMAL
            var oldRingVol = -1
            var oldAlarmVol = -1
            try {
                audio = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    ?: throw IllegalStateException("audio service unavailable")
                oldMode = audio.ringerMode
                oldRingVol = audio.getStreamVolume(AudioManager.STREAM_RING)
                oldAlarmVol = audio.getStreamVolume(AudioManager.STREAM_ALARM)
                // Best effort: without DND policy access this throws and we
                // still ring via the alarm stream below.
                try {
                    audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
                } catch (t: Throwable) {
                    Log.w(TAG, "ringer mode change blocked: ${t.message}")
                }
                audio.setStreamVolume(
                    AudioManager.STREAM_RING,
                    audio.getStreamMaxVolume(AudioManager.STREAM_RING), 0
                )
                audio.setStreamVolume(
                    AudioManager.STREAM_ALARM,
                    audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0
                )
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: throw IllegalStateException("no ringtone found on phone")
                ringtone = RingtoneManager.getRingtone(app, uri)
                    ?: throw IllegalStateException("ringtone could not load")
                ringtone.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                ringtone.play()
                reply(app, "Ringing at full volume for ${seconds}s (battery ${batteryText(app)})")
                Thread.sleep(seconds * 1000L)
            } catch (t: Throwable) {
                Log.e(TAG, "RING failed", t)
                reply(app, "RING failed: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                try { ringtone?.stop() } catch (_: Throwable) { }
                try {
                    audio?.let {
                        if (oldRingVol >= 0) it.setStreamVolume(AudioManager.STREAM_RING, oldRingVol, 0)
                        if (oldAlarmVol >= 0) it.setStreamVolume(AudioManager.STREAM_ALARM, oldAlarmVol, 0)
                        try { it.ringerMode = oldMode } catch (_: Throwable) { }
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "ring restore failed: ${t.message}")
                }
                ringing.set(false)
            }
        }
    }

    /** High-priority notification that also shows on the lock screen. */
    private fun handleBanner(context: Context, rest: String) {
        val text = rest.trim()
        if (text.isEmpty()) {
            reply(context, "Format: BANNER your message")
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            reply(context, "BANNER failed: notification permission not granted to Aura")
            return
        }
        showNotice(context, "Notice", text, BANNER_NOTIFICATION_ID)
        reply(context, "Banner shown: $text")
    }

    /**
     * Shared high-priority, lock-screen-visible notice used by BANNER and NOTE.
     * Throws if the notification service is unavailable; callers check the
     * POST_NOTIFICATIONS permission first when the notice is the whole point.
     */
    private fun showNotice(context: Context, title: String, text: String, id: Int) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: throw IllegalStateException("notification service unavailable")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            nm.getNotificationChannel(BANNER_CHANNEL_ID) == null
        ) {
            val channel = NotificationChannel(
                BANNER_CHANNEL_ID, "Owner banner", NotificationManager.IMPORTANCE_HIGH
            )
            channel.description = "Notices the owner sends to this phone by SMS"
            channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            nm.createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, BANNER_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setPriority(Notification.PRIORITY_HIGH)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .build()
        nm.notify(id, notification)
    }

    private fun handleBlink(context: Context, rest: String) {
        val times = (rest.trim().toIntOrNull() ?: 3).coerceIn(1, 20)
        val cameraId = torchCameraId(context)
        if (cameraId == null) {
            reply(context, "BLINK failed: no torch on this phone")
            return
        }
        if (!blinking.compareAndSet(false, true)) {
            reply(context, "Already blinking.")
            return
        }
        val app = context.applicationContext
        effectExecutor.execute {
            try {
                repeat(times) {
                    setTorch(app, cameraId, true)
                    Thread.sleep(350)
                    setTorch(app, cameraId, false)
                    Thread.sleep(350)
                }
                reply(app, "Blinked torch $times time(s)")
            } catch (t: Throwable) {
                Log.e(TAG, "BLINK failed", t)
                reply(app, "BLINK failed: ${t.message ?: t.javaClass.simpleName}")
            } finally {
                try { setTorch(app, cameraId, false) } catch (_: Throwable) { }
                blinking.set(false)
            }
        }
    }

    private fun handleFlashlight(context: Context, rest: String) {
        val cameraId = torchCameraId(context)
        if (cameraId == null) {
            reply(context, "FLASHLIGHT failed: no torch on this phone")
            return
        }
        val target = when (rest.trim().uppercase(Locale.US)) {
            "ON", "1", "TRUE" -> true
            "OFF", "0", "FALSE" -> false
            "" -> !torchOn
            else -> {
                reply(context, "Format: FLASHLIGHT, FLASHLIGHT ON or FLASHLIGHT OFF")
                return
            }
        }
        setTorch(context, cameraId, target)
        reply(context, "Flashlight ${if (target) "ON" else "OFF"}")
    }

    /** First camera that reports a flash unit, or null. Torch only — never opens the camera. */
    private fun torchCameraId(context: Context): String? {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        registerTorchCallback(cm)
        for (id in cm.cameraIdList) {
            val hasFlash = try {
                cm.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } catch (t: Throwable) {
                false
            }
            if (hasFlash) return id
        }
        return null
    }

    private fun registerTorchCallback(cm: CameraManager) {
        if (torchCallbackRegistered) return
        torchCallbackRegistered = true
        try {
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                    torchOn = enabled
                }
            }, null)
        } catch (t: Throwable) {
            Log.w(TAG, "torch callback failed: ${t.message}")
        }
    }

    private fun setTorch(context: Context, cameraId: String, on: Boolean) {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: throw IllegalStateException("camera service unavailable")
        cm.setTorchMode(cameraId, on)
        torchOn = on
    }

    // --------------------------------------------------------- control commands

    private fun handleRingerMode(context: Context, silent: Boolean) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: throw IllegalStateException("audio service unavailable")
        val target = if (silent) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
        try {
            audio.ringerMode = target
        } catch (t: SecurityException) {
            reply(
                context,
                "${if (silent) "SILENT" else "NORMAL"} failed: DND policy access nahi hai " +
                    "(Settings > Do Not Disturb access me Aura ko allow karo)"
            )
            return
        }
        val actual = audio.ringerMode
        if (actual == target) {
            reply(context, "Ringer ${if (silent) "SILENT" else "NORMAL"}")
        } else {
            val name = when (actual) {
                AudioManager.RINGER_MODE_SILENT -> "SILENT"
                AudioManager.RINGER_MODE_VIBRATE -> "VIBRATE"
                else -> "NORMAL"
            }
            reply(context, "Ringer abhi $name hai — change apply nahi hua (DND policy access check karo)")
        }
    }

    private fun handleVolume(context: Context, up: Boolean) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: throw IllegalStateException("audio service unavailable")
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            0
        )
        val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val percent = if (max > 0) cur * 100 / max else 0
        reply(context, "Media volume: $percent%")
    }

    /**
     * Launches an installed app by its visible label: exact match first
     * (case-insensitive), then substring match. Needs QUERY_ALL_PACKAGES
     * (already declared in the manifest) to see other apps on Android 11+.
     */
    private fun handleOpen(context: Context, rest: String) {
        val query = rest.trim()
        if (query.isEmpty()) {
            reply(context, "Format: OPEN app name (e.g. OPEN WhatsApp)")
            return
        }
        val pm = context.packageManager
        data class Candidate(val label: String, val pkg: String)
        val candidates = ArrayList<Candidate>()
        for (appInfo in pm.getInstalledApplications(0)) {
            if (pm.getLaunchIntentForPackage(appInfo.packageName) == null) continue
            val label = try {
                pm.getApplicationLabel(appInfo).toString()
            } catch (t: Throwable) {
                appInfo.packageName
            }
            candidates.add(Candidate(label, appInfo.packageName))
        }
        val match = candidates.firstOrNull { it.label.equals(query, ignoreCase = true) }
            ?: candidates.filter { it.label.contains(query, ignoreCase = true) }
                .minByOrNull { it.label.length }
        if (match == null) {
            reply(context, "App nahi mila: $query")
            return
        }
        val intent = pm.getLaunchIntentForPackage(match.pkg)
        if (intent == null) {
            reply(context, "App nahi khul sakta: ${match.label}")
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        reply(context, "Opening ${match.label}")
    }

    // -------------------------------------------------- accessibility commands

    private fun accessibilityOrReply(context: Context): AuraAccessibilityService? {
        val service = AuraAccessibilityService.instance
        if (service == null) {
            reply(
                context,
                "Accessibility service OFF hai — phone ki Settings > Accessibility me " +
                    "Aura ON karo, tab ye command chalega"
            )
        }
        return service
    }

    private fun handleGlobalAction(context: Context, action: String) {
        val service = accessibilityOrReply(context) ?: return
        val ok = when (action) {
            "BACK" -> service.performBackResult()
            "HOME" -> service.performHomeResult()
            "NOTIFICATIONS" -> service.performNotificationsResult()
            "QUICKSETTINGS" -> service.performQuickSettingsResult()
            else -> service.performRecentsResult()
        }
        reply(context, if (ok) "$action done" else "$action failed: system ne action reject kiya")
    }

    private fun handleScroll(context: Context) {
        val service = accessibilityOrReply(context) ?: return
        service.performScroll("down")
        reply(context, "Scroll down bheja")
    }

    private fun handleSwipe(context: Context, rest: String) {
        val direction = rest.trim().uppercase(Locale.US)
        if (direction !in setOf("DOWN", "LEFT", "RIGHT")) {
            reply(context, "Format: SWIPE DOWN, SWIPE LEFT or SWIPE RIGHT")
            return
        }
        val service = accessibilityOrReply(context) ?: return
        val metrics = context.resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val cx = w / 2
        val cy = h / 2
        when (direction) {
            "DOWN" -> service.performSwipe(cx, (h * 0.25f).toInt(), cx, (h * 0.75f).toInt(), 350)
            "LEFT" -> service.performSwipe((w * 0.8f).toInt(), cy, (w * 0.2f).toInt(), cy, 350)
            else -> service.performSwipe((w * 0.2f).toInt(), cy, (w * 0.8f).toInt(), cy, 350)
        }
        reply(context, "Swipe $direction bheja")
    }

    private fun handleTap(context: Context, doubleTap: Boolean) {
        val service = accessibilityOrReply(context) ?: return
        val metrics = context.resources.displayMetrics
        val cx = metrics.widthPixels / 2
        val cy = metrics.heightPixels / 2
        val first = service.performTap(cx, cy)
        if (!doubleTap) {
            reply(context, if (first) "Tap done (screen center)" else "Tap failed: gesture reject hua")
            return
        }
        effectExecutor.execute {
            try {
                Thread.sleep(250)
                val second = service.performTap(cx, cy)
                reply(
                    context,
                    if (first && second) "Double tap done (screen center)"
                    else "Double tap adhoora: pehla=$first dusra=$second"
                )
            } catch (t: Throwable) {
                reply(context, "DOUBLE TAP failed: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    private fun handleDoubleTap(context: Context, rest: String) {
        if (!rest.trim().equals("TAP", ignoreCase = true)) {
            reply(context, "Format: DOUBLE TAP")
            return
        }
        handleTap(context, doubleTap = true)
    }

    // ------------------------------------------- navigation / screen commands

    private fun handleLock(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            reply(context, "LOCK failed: ye Android version (API ${Build.VERSION.SDK_INT}) lock action support nahi karta, API 28+ chahiye")
            return
        }
        val service = accessibilityOrReply(context) ?: return
        val ok = service.performLockResult()
        reply(context, if (ok) "Screen lock kar di" else "LOCK failed: system ne action reject kiya")
    }

    /**
     * Wakes the display via the existing ScreenWakeActivity (setTurnScreenOn).
     * It deliberately does not dismiss the keyguard: a locked phone wakes to
     * the lock screen. Background launch relies on the SYSTEM_ALERT_WINDOW
     * exemption the app already holds; if the launch throws, we say so.
     */
    private fun handleWake(context: Context) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isInteractive == true) {
            reply(context, "Screen pehle se ON hai")
            return
        }
        val intent = Intent(context, ScreenWakeActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_NO_ANIMATION or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        )
        context.startActivity(intent)
        reply(context, "Screen wake bheja (lock hai to lock screen dikhegi)")
    }

    // ------------------------------------------------ voice / clock / call

    /**
     * Speaks [rest] loudly via a one-shot TextToSpeech on the alarm stream
     * (so a silent ringer does not swallow it; total-silence DND still can).
     * Devanagari text uses hi-IN, everything else en-IN with en-US fallback.
     * The engine is always shut down when the utterance ends, errors, or
     * after a 30s timeout — it never stays bound.
     */
    private fun handleSay(context: Context, rest: String) {
        val text = rest.trim()
        if (text.isEmpty()) {
            reply(context, "Format: SAY jo bolna hai woh text")
            return
        }
        if (text.length > MAX_SAY_CHARS) {
            reply(context, "SAY failed: text bahut lamba hai (max $MAX_SAY_CHARS characters)")
            return
        }
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        main.post {
            var tts: TextToSpeech? = null
            val finished = AtomicBoolean(false)
            fun finish(message: String) {
                if (!finished.compareAndSet(false, true)) return
                try { tts?.stop() } catch (_: Throwable) { }
                try { tts?.shutdown() } catch (_: Throwable) { }
                reply(app, message)
            }
            try {
                tts = TextToSpeech(app) init@{ status ->
                    if (status != TextToSpeech.SUCCESS) {
                        finish("SAY failed: TTS engine start nahi hua (status $status)")
                        return@init
                    }
                    try {
                        val engine = tts ?: return@init
                        val hindi = text.any { it in '\u0900'..'\u097F' }
                        val wanted = if (hindi) Locale("hi", "IN") else Locale("en", "IN")
                        var langResult = engine.setLanguage(wanted)
                        if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                            langResult == TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            langResult = engine.setLanguage(Locale.US)
                        }
                        if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                            langResult == TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            finish("SAY failed: is phone me ${if (hindi) "Hindi" else "English"} TTS voice nahi hai")
                            return@init
                        }
                        engine.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) { }
                            override fun onDone(utteranceId: String?) =
                                finish("Bol diya: $text")
                            @Deprecated("Deprecated in API level 21")
                            override fun onError(utteranceId: String?) =
                                finish("SAY failed: bolte waqt TTS error aaya")
                            override fun onError(utteranceId: String?, errorCode: Int) =
                                finish("SAY failed: bolte waqt TTS error aaya (code $errorCode)")
                        })
                        val spoken = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "remote-say")
                        if (spoken != TextToSpeech.SUCCESS) {
                            finish("SAY failed: TTS ne utterance reject kiya")
                            return@init
                        }
                        main.postDelayed({ finish("SAY timeout: 30s me bolna khatam nahi hua, TTS band kar diya") }, 30_000L)
                    } catch (t: Throwable) {
                        finish("SAY failed: ${t.message ?: t.javaClass.simpleName}")
                    }
                }
            } catch (t: Throwable) {
                finish("SAY failed: ${t.message ?: t.javaClass.simpleName}")
            }
        }
    }

    private fun handleAlarm(context: Context, rest: String) {
        val parts = rest.trim().split(Regex("\\s+"), 2)
        val timePart = parts.getOrNull(0).orEmpty()
        val label = parts.getOrNull(1)?.trim().orEmpty()
        val match = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(timePart)
        val hour = match?.groupValues?.get(1)?.toIntOrNull()
        val minute = match?.groupValues?.get(2)?.toIntOrNull()
        if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59) {
            reply(context, "Format: ALARM HH:MM [label] — 24-hour time, e.g. ALARM 07:30 uthna hai")
            return
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            if (label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            reply(context, "ALARM failed: is phone me koi clock/alarm app nahi mila")
            return
        }
        context.startActivity(intent)
        val hhmm = String.format(Locale.US, "%02d:%02d", hour, minute)
        reply(context, "Alarm set: $hhmm${if (label.isNotEmpty()) " ($label)" else ""}")
    }

    private fun handleTimer(context: Context, rest: String) {
        val minutes = rest.trim().toIntOrNull()
        if (minutes == null || minutes !in 1..1440) {
            reply(context, "Format: TIMER <minutes> (1-1440), e.g. TIMER 10")
            return
        }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
            putExtra(AlarmClock.EXTRA_MESSAGE, "Aura timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            reply(context, "TIMER failed: is phone me koi clock/timer app nahi mila")
            return
        }
        context.startActivity(intent)
        reply(context, "Timer set: $minutes minute")
    }

    /**
     * Opens the dialer pre-filled with the OWNER number only — never any
     * other number, and ACTION_DIAL means the call itself still needs a tap
     * on the phone (no CALL_PHONE permission is used).
     */
    private fun handleCallback(context: Context) {
        val owner = SmsConfig.ownerNumber.trim()
        if (owner.isEmpty()) {
            reply(context, "CALLBACK failed: owner number set nahi hai (Remote SMS settings me set karo)")
            return
        }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$owner"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) == null) {
            reply(context, "CALLBACK failed: is phone me dialer app nahi mila")
            return
        }
        context.startActivity(intent)
        reply(context, "Dialer khol diya owner number ke saath — call lagane ke liye phone par call button dabana hoga")
    }

    // ------------------------------------------------------- device control

    private fun handleBrightness(context: Context, rest: String) {
        val percent = rest.trim().toIntOrNull()
        if (percent == null || percent !in 1..100) {
            reply(context, "Format: BRIGHTNESS <1-100>, e.g. BRIGHTNESS 70")
            return
        }
        if (!Settings.System.canWrite(context)) {
            reply(
                context,
                "BRIGHTNESS failed: Aura ko system settings badalne ki permission nahi hai " +
                    "(phone Settings > Apps > Aura > Modify system settings ON karo)"
            )
            return
        }
        val value = (percent * 255 / 100).coerceIn(1, 255)
        val modeOk = Settings.System.putInt(
            context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        val valueOk = Settings.System.putInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value
        )
        if (!modeOk || !valueOk) {
            reply(context, "BRIGHTNESS failed: system ne setting save nahi ki")
            return
        }
        val actual = Settings.System.getInt(
            context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1
        )
        val actualPercent = if (actual >= 0) actual * 100 / 255 else percent
        reply(context, "Brightness: $actualPercent% (manual mode)")
    }

    private fun handleDnd(context: Context, rest: String) {
        val on = when (rest.trim().uppercase(Locale.US)) {
            "ON", "1", "TRUE" -> true
            "OFF", "0", "FALSE" -> false
            else -> {
                reply(context, "Format: DND ON ya DND OFF")
                return
            }
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: throw IllegalStateException("notification service unavailable")
        if (!nm.isNotificationPolicyAccessGranted) {
            reply(
                context,
                "DND failed: Aura ko Do Not Disturb access nahi hai " +
                    "(phone Settings > Do Not Disturb access me Aura ko allow karo)"
            )
            return
        }
        // ON = priority-only (alarms still ring), OFF = everything allowed.
        nm.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        val actual = nm.currentInterruptionFilter
        val applied = if (on) {
            actual == NotificationManager.INTERRUPTION_FILTER_PRIORITY ||
                actual == NotificationManager.INTERRUPTION_FILTER_NONE
        } else {
            actual == NotificationManager.INTERRUPTION_FILTER_ALL
        }
        if (applied) {
            reply(context, if (on) "DND ON (priority mode — alarm bajega)" else "DND OFF")
        } else {
            reply(context, "DND change apply nahi hua (current filter: $actual)")
        }
    }

    private fun handleMusic(context: Context, rest: String) {
        val action = rest.trim().uppercase(Locale.US)
        val keyCode = when (action) {
            "PLAY" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "PAUSE" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "NEXT" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "PREV", "PREVIOUS" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> {
                reply(context, "Format: MUSIC PLAY, MUSIC PAUSE, MUSIC NEXT ya MUSIC PREV")
                return
            }
        }
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: throw IllegalStateException("audio service unavailable")
        val now = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        audio.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        val playing = try { audio.isMusicActive } catch (_: Throwable) { false }
        reply(
            context,
            "MUSIC $action bheja (abhi music ${if (playing) "chal raha hai" else "nahi chal raha"} — " +
                "koi music app open na ho to kuch nahi hoga)"
        )
    }

    // ------------------------------------------------------------ open / save

    private fun handleYoutube(context: Context, rest: String) {
        val query = rest.trim()
        if (query.isEmpty()) {
            reply(context, "Format: YOUTUBE <search>, e.g. YOUTUBE lofi music")
            return
        }
        val url = "https://www.youtube.com/results?search_query=" +
            URLEncoder.encode(query, "UTF-8")
        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage("com.google.android.youtube")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (appIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(appIntent)
            reply(context, "YouTube khola: $query")
            return
        }
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (webIntent.resolveActivity(context.packageManager) == null) {
            reply(context, "YOUTUBE failed: na YouTube app mila na browser")
            return
        }
        context.startActivity(webIntent)
        reply(context, "YouTube app nahi mila, browser me khola: $query")
    }

    private fun handleSearch(context: Context, rest: String) {
        val query = rest.trim()
        if (query.isEmpty()) {
            reply(context, "Format: SEARCH <text>, e.g. SEARCH weather today")
            return
        }
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (searchIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(searchIntent)
            reply(context, "Search khola: $query")
            return
        }
        val url = "https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8")
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (webIntent.resolveActivity(context.packageManager) == null) {
            reply(context, "SEARCH failed: koi browser/search app nahi mila")
            return
        }
        context.startActivity(webIntent)
        reply(context, "Browser search khola: $query")
    }

    /** Saves the note in the module's SharedPrefs (last 20 kept) and shows it as a notice. */
    private fun handleNote(context: Context, rest: String) {
        val text = rest.trim()
        if (text.isEmpty()) {
            reply(context, "Format: NOTE <text>")
            return
        }
        val prefs = context.getSharedPreferences(SmsConfig.PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_NOTES, "").orEmpty()
        val lines = (listOf("${fullTimeText()} | $text") +
            existing.split("\n").filter { it.isNotBlank() })
            .take(MAX_NOTES_KEPT)
        val saved = prefs.edit().putString(KEY_NOTES, lines.joinToString("\n")).commit()
        if (!saved) {
            reply(context, "NOTE failed: note save nahi hua")
            return
        }
        val notified = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                false
            } else {
                showNotice(context, "Note", text, NOTE_NOTIFICATION_ID)
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "note notification failed: ${t.message}")
            false
        }
        reply(
            context,
            "Note save ho gaya: $text" +
                if (notified) " (notification bhi dikha di)" else " (notification permission nahi hai, sirf save hua)"
        )
    }

    private fun handleApps(context: Context) {
        val pm = context.packageManager
        val labels = ArrayList<String>()
        for (appInfo in pm.getInstalledApplications(0)) {
            if (pm.getLaunchIntentForPackage(appInfo.packageName) == null) continue
            val label = try {
                pm.getApplicationLabel(appInfo).toString()
            } catch (_: Throwable) {
                appInfo.packageName
            }
            if (label.isNotBlank()) labels.add(label)
        }
        labels.sortWith(String.CASE_INSENSITIVE_ORDER)
        val shown = labels.take(35)
        val sb = StringBuilder("Apps (${labels.size} total, pehle ${shown.size}):\n")
        sb.append(shown.joinToString(", "))
        if (labels.size > shown.size) sb.append("\n...aur ${labels.size - shown.size} apps")
        var text = sb.toString()
        if (text.length > MAX_LIST_REPLY_CHARS) text = text.take(MAX_LIST_REPLY_CHARS) + "..."
        reply(context, text)
    }

    // ------------------------------------------------------------ info commands

    private fun uptimeText(): String {
        val totalMinutes = SystemClock.elapsedRealtime() / 60_000L
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60
        val parts = ArrayList<String>()
        if (days > 0) parts.add("${days}d")
        if (hours > 0 || days > 0) parts.add("${hours}h")
        parts.add("${minutes}m")
        return "Uptime: phone ${parts.joinToString(" ")} se on hai"
    }

    private fun chargingText(context: Context): String {
        val intent: Intent? = context.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        ) ?: return "Charging: unknown (battery info nahi mili)"
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val source = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless charger"
            else -> ""
        }
        val state = when {
            status == BatteryManager.BATTERY_STATUS_FULL -> "full charge ho gaya"
            status == BatteryManager.BATTERY_STATUS_CHARGING ->
                "charging ho raha hai${if (source.isNotEmpty()) " ($source)" else ""}"
            plugged != 0 -> "charger laga hai par charging nahi ho rahi${if (source.isNotEmpty()) " ($source)" else ""}"
            else -> "charging nahi ho rahi (charger nahi laga)"
        }
        return "Charging: $state${if (percent >= 0) ", battery $percent%" else ""}"
    }

    private fun simText(context: Context): String {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return "SIM: telephony service nahi mili"
        // Operator names need no runtime permission; anything blank is
        // reported as-is instead of guessing.
        val network = try { tm.networkOperatorName?.trim().orEmpty() } catch (_: Throwable) { "" }
        val sim = try { tm.simOperatorName?.trim().orEmpty() } catch (_: Throwable) { "" }
        val roaming = try { tm.isNetworkRoaming } catch (_: Throwable) { false }
        return when {
            network.isNotEmpty() && sim.isNotEmpty() && !network.equals(sim, ignoreCase = true) ->
                "SIM: network $network, SIM operator $sim${if (roaming) " (roaming)" else ""}"
            network.isNotEmpty() -> "SIM: $network${if (roaming) " (roaming)" else ""}"
            sim.isNotEmpty() -> "SIM: $sim (network naam nahi mila — signal/airplane mode check karo)"
            else -> "SIM: operator naam nahi mila (SIM nahi hai, ya airplane mode / no signal hai)"
        }
    }

    private fun storageText(): String {
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = stat.availableBytes / 1_000_000_000.0
        val totalGb = stat.totalBytes / 1_000_000_000.0
        return String.format(Locale.US, "Storage: %.1f GB free / %.1f GB total", freeGb, totalGb)
    }

    private fun networkText(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "unknown"
        val network = cm.activeNetwork ?: return "none"
        val caps = cm.getNetworkCapabilities(network) ?: return "none"
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "connected (other)"
        }
    }

    private fun handleVibrate(context: Context, rest: String) {
        val seconds = (rest.trim().toIntOrNull() ?: 2).coerceIn(1, 10)
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator == null || !vibrator.hasVibrator()) {
            reply(context, "VIBRATE failed: is phone me vibrator nahi mila")
            return
        }
        vibrator.vibrate(VibrationEffect.createOneShot(seconds * 1000L, VibrationEffect.DEFAULT_AMPLITUDE))
        reply(context, "Vibrating ${seconds}s")
    }

    // ----------------------------------------------------------------- helpers

    private fun statusText(context: Context): String = buildString {
        append("STATUS\n")
        append("Battery: ").append(batteryText(context)).append('\n')
        append("SMS stored: ").append(SmsStore.count()).append('\n')
        append("Forwarding: ").append(if (SmsConfig.forwardingEnabled) "ON" else "OFF").append('\n')
        append("Auto-reply: ").append(if (SmsConfig.autoReplyEnabled) "ON" else "OFF").append('\n')
        append("Queued forwards: ").append(SmsConfig.queue().length()).append('\n')
        append("Time: ").append(timeText(System.currentTimeMillis()))
    }

    private fun helpText(): String = buildString {
        append("Remote SMS commands (owner only):\n")
        append("STATUS/PING/BATTERY/TIME/STORAGE/NET/UPTIME/CHARGING/SIM - phone ki info\n")
        append("APPS - installed apps ke naam\n")
        append("SEND <number>|<text> - SMS bhejo\n")
        append("FORWARD ON|OFF, LIST <n>\n")
        append("RING [sec] - full volume ring (max 120)\n")
        append("BANNER <text> - lock screen notice\n")
        append("NOTE <text> - note save + notification\n")
        append("SAY <text> - phone zor se bolega\n")
        append("BLINK [n] / FLASHLIGHT [ON|OFF] - torch\n")
        append("VIBRATE [sec] (max 10)\n")
        append("SILENT / NORMAL - ringer mode\n")
        append("DND ON|OFF, VOLUME+ / VOLUME-\n")
        append("BRIGHTNESS <1-100>\n")
        append("MUSIC PLAY|PAUSE|NEXT|PREV\n")
        append("OPEN <app name> - app kholo\n")
        append("YOUTUBE <search> / SEARCH <text>\n")
        append("ALARM HH:MM [label] / TIMER <minutes>\n")
        append("CALLBACK - owner number ka dialer kholo\n")
        append("HOME/BACK/RECENT/NOTIFICATIONS/QUICKSETTINGS/LOCK - navigation (accessibility ON chahiye)\n")
        append("WAKE - screen on karo\n")
        append("SCROLL, SWIPE DOWN|LEFT|RIGHT, TAP, DOUBLE TAP (accessibility ON chahiye)\n")
        append("HELP - ye list")
    }

    private fun reply(context: Context, text: String) {
        val sink = replySinkLocal.get()
            ?: replySinkFallback?.takeIf { System.currentTimeMillis() <= replySinkFallbackUntilMs }
        if (sink != null) {
            try {
                sink(text)
            } catch (t: Throwable) {
                Log.w(TAG, "channel reply failed: ${t.message}")
            }
            return
        }
        val result = SmsSender.replyToOwner(context, text)
        if (!result.success) Log.w(TAG, "reply failed: ${result.message}")
    }

    private fun batteryText(context: Context): String {
        return try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val intent: Intent? = context.registerReceiver(null, filter)
            if (intent == null) return "unknown"
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
            when {
                percent < 0 -> "unknown"
                charging -> "$percent% (charging)"
                else -> "$percent%"
            }
        } catch (t: Throwable) {
            Log.w(TAG, "battery read failed: ${t.message}")
            "unknown"
        }
    }

    private fun timeText(ts: Long): String {
        return try {
            SimpleDateFormat("dd-MM HH:mm", Locale.US).format(Date(ts))
        } catch (t: Throwable) {
            ts.toString()
        }
    }

    private fun fullTimeText(): String {
        return try {
            SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US).format(Date())
        } catch (t: Throwable) {
            System.currentTimeMillis().toString()
        }
    }

    /** Stops a runaway loop from turning into hundreds of SMS. */
    private fun rateLimited(): Boolean {
        val now = System.currentTimeMillis()
        val recent = SmsConfig.commandLog().filter { now - it <= 60_000L }.toMutableList()
        if (recent.size >= MAX_COMMANDS_PER_MINUTE) {
            SmsConfig.saveCommandLog(recent)
            return true
        }
        recent.add(now)
        SmsConfig.saveCommandLog(recent)
        return false
    }
}
