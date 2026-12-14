package com.aura.aura_ui.presence.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File

/**
 * Iris v18 — live wallpaper setup helpers. Android only lets the user pick
 * a live wallpaper from the system picker, so Iris opens that picker aimed
 * at its own wallpaper and reports honestly whether the picker opened and
 * whether Iris is the current wallpaper. It never claims the wallpaper is
 * set when only the picker was shown.
 */
/** Wallpaper look chosen in Character & Wallpaper (v23). */
enum class WallpaperStyle(val label: String, val blurb: String) {
    LIVE_CHARACTER(
        "Live Character",
        "Tumhari bheji hui character poori lambai mein home screen par " +
            "jeevant — naram bob, chamak, dil udte hue; sunte/bolte waqt " +
            "react karti hai. Apni photo se badal bhi sakte ho.",
    ),
    ORB_CHARACTER(
        "Orb Character",
        "Orb wali ladki sheeshe ke gole mein — haath hilati, gehra blush, " +
            "dil udte hue.",
    ),
    SIRI_ORB(
        "Siri Orb",
        "Bada rang-biranga behta Orb — cyan, baingani, gulabi; sunte/bolte " +
            "waqt asal voice state par pulse karta hai.",
    ),
    CHARACTER(
        "Companion Face",
        "Persona ke rang wala chhota companion chehra.",
    ),
}

enum class CharacterExpression(val label: String) {
    AUTO("Auto (voice state)"), HAPPY("Happy"), SHY("Shy"), THINKING("Thinking"),
}

enum class WigglePart(val label: String) {
    WHOLE("Whole character"), HAIR("Hair"), FACE("Face"), HAND("Hand"),
}

object WallpaperSetup {

    private const val PREFS = "aura_voice_settings"
    private const val KEY_STYLE = "wallpaper_style"

    fun style(context: Context): WallpaperStyle =
        runCatching {
            WallpaperStyle.valueOf(
                context.applicationContext
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .getString(KEY_STYLE, null) ?: "",
            )
        }.getOrDefault(WallpaperStyle.LIVE_CHARACTER)

    fun setStyle(context: Context, style: WallpaperStyle) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_STYLE, style.name).apply()
    }

    fun component(context: Context): ComponentName =
        ComponentName(context.applicationContext, IrisWallpaperService::class.java)

    /** True only when Iris's live wallpaper is the one currently set. */
    fun isActive(context: Context): Boolean = runCatching {
        val info = WallpaperManager.getInstance(context.applicationContext).wallpaperInfo
        info != null && info.packageName == context.packageName &&
            info.serviceName == IrisWallpaperService::class.java.name
    }.getOrDefault(false)

    /**
     * Open the system live-wallpaper picker on the Iris wallpaper.
     * Returns true when a picker actually opened.
     */
    fun openPicker(context: Context): Boolean {
        val app = context.applicationContext
        val targeted = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component(app))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { app.startActivity(targeted); true }.getOrDefault(false)) return true
        // Some ROMs hide the targeted picker; the general wallpaper chooser
        // still lists Iris under Live wallpapers.
        val general = Intent(Intent.ACTION_SET_WALLPAPER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { app.startActivity(general); true }.getOrDefault(false)
    }

    // ── Custom character photo (v24) ────────────────────────────────────
    // The user can give his own live-character photo; it is copied into
    // app-private storage (never uploaded) and the wallpaper draws it
    // inside the glass globe instead of the bundled character. Removing
    // it falls back to the approved Orb girl.

    private fun customPhotoFile(context: Context): File =
        File(context.applicationContext.filesDir, "wallpaper_character_photo")

    fun hasCustomPhoto(context: Context): Boolean =
        runCatching { customPhotoFile(context).length() > 0 }.getOrDefault(false)

    /** Copy [uri] into private storage. True only when bytes landed. */
    fun saveCustomPhoto(context: Context, uri: Uri): Boolean = runCatching {
        val app = context.applicationContext
        val input = app.contentResolver.openInputStream(uri) ?: return false
        input.use { stream ->
            customPhotoFile(app).outputStream().use { out -> stream.copyTo(out) }
        }
        hasCustomPhoto(app) && loadCustomPhoto(app) != null
    }.getOrDefault(false)

    fun clearCustomPhoto(context: Context) {
        runCatching { customPhotoFile(context).delete() }
    }

    /** Downsampled decode (max ~900px) so the wallpaper stays light. */
    fun loadCustomPhoto(context: Context): Bitmap? = runCatching {
        val file = customPhotoFile(context)
        if (!file.exists() || file.length() == 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / sample > 900 || bounds.outHeight / sample > 900) {
            sample *= 2
        }
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }.getOrNull()

    // ── Wiggle customize (v24) ──────────────────────────────────────────
    // Vivo-style: pick a part, set wiggle intensity/speed, tap reaction.
    // Parts are whole character / hair / face / hand only.

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun wigglePart(context: Context): WigglePart = runCatching {
        WigglePart.valueOf(prefs(context).getString("wiggle_part", null) ?: "")
    }.getOrDefault(WigglePart.WHOLE)

    fun setWigglePart(context: Context, part: WigglePart) {
        prefs(context).edit().putString("wiggle_part", part.name).apply()
    }

    /** 0..1, default 0.5. */
    fun wiggleIntensity(context: Context): Float =
        prefs(context).getFloat("wiggle_intensity", 0.5f).coerceIn(0f, 1f)

    fun setWiggleIntensity(context: Context, value: Float) {
        prefs(context).edit().putFloat("wiggle_intensity", value.coerceIn(0f, 1f)).apply()
    }

    /** 0.5..2.0, default 1. */
    fun wiggleSpeed(context: Context): Float =
        prefs(context).getFloat("wiggle_speed", 1f).coerceIn(0.5f, 2f)

    fun setWiggleSpeed(context: Context, value: Float) {
        prefs(context).edit().putFloat("wiggle_speed", value.coerceIn(0.5f, 2f)).apply()
    }

    fun tapReaction(context: Context): Boolean =
        prefs(context).getBoolean("wiggle_tap_reaction", true)

    fun setTapReaction(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("wiggle_tap_reaction", on).apply()
    }

    fun expression(context: Context): CharacterExpression = runCatching {
        CharacterExpression.valueOf(prefs(context).getString("expression", null) ?: "")
    }.getOrDefault(CharacterExpression.AUTO)

    fun setExpression(context: Context, expression: CharacterExpression) {
        prefs(context).edit().putString("expression", expression.name).apply()
    }
}
