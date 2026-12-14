package com.aura.aura_ui.presence.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * Iris v18 — live wallpaper setup helpers. Android only lets the user pick
 * a live wallpaper from the system picker, so Iris opens that picker aimed
 * at its own wallpaper and reports honestly whether the picker opened and
 * whether Iris is the current wallpaper. It never claims the wallpaper is
 * set when only the picker was shown.
 */
/** Wallpaper look chosen in Character & Wallpaper (v23). */
enum class WallpaperStyle(val label: String, val blurb: String) {
    SIRI_ORB(
        "Siri Orb",
        "Bada rang-biranga behta Orb — cyan, baingani, gulabi; sunte/bolte " +
            "waqt asal voice state par pulse karta hai.",
    ),
    CHARACTER(
        "Character",
        "Persona ke rang wala companion chehra, pehle jaisa.",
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
        }.getOrDefault(WallpaperStyle.SIRI_ORB)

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
}
