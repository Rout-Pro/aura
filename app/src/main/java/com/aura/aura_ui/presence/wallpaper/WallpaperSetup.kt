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
    ORB_CHARACTER(
        "Orb Character",
        "Orb wali ladki sheeshe ke gole mein — haath hilati, gehra blush, " +
            "dil udte hue. Apni photo do to wohi gole mein aa jayegi.",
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
        }.getOrDefault(WallpaperStyle.ORB_CHARACTER)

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

    // ── Custom character photo (v24, globe since v27) ───────────────────
    // The user can give his own character photo; it is copied into
    // app-private storage (never uploaded) and the wallpaper draws it
    // inside the glass globe instead of the bundled Orb girl. Removing
    // it falls back to the approved Orb girl.

    private fun customPhotoFile(context: Context): File =
        File(context.applicationContext.filesDir, "wallpaper_character_photo")

    fun hasCustomPhoto(context: Context): Boolean =
        runCatching { customPhotoFile(context).length() > 0 }.getOrDefault(false)

    /**
     * Save [uri] into private storage with v36 auto-fit: background
     * removal attempt + face/subject detection, scaled and centred so
     * the whole subject fits inside the globe circle (head never cut).
     * Falls back to a plain copy when processing fails. Call off the
     * main thread. True only when a readable photo landed.
     */
    fun saveCustomPhoto(context: Context, uri: Uri): Boolean = runCatching {
        val app = context.applicationContext
        val bytes = app.contentResolver.openInputStream(uri)
            ?.use { it.readBytes() } ?: return false
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        if (decoded == null) {
            customPhotoFile(app).writeBytes(bytes)
        } else {
            val longest = maxOf(decoded.width, decoded.height)
            val scaled = if (longest > 1600) {
                val scale = 1600f / longest
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                decoded
            }
            val cutout = com.aura.aura_ui.presentation.components
                .removeBackgroundFloodFill(scaled)
            val fitted = com.aura.aura_ui.presentation.components.OrbPhotoFit
                .autoFit(cutout ?: scaled).bitmap
            customPhotoFile(app).outputStream().use { out ->
                fitted.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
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

}
