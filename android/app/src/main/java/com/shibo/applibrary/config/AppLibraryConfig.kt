package com.shibo.applibrary.config

import android.content.Context
import android.provider.Settings

object AppLibraryConfig {
    const val KEY_ENABLED = "shibo_applib_enabled"
    const val KEY_BLUR_RADIUS = "shibo_applib_blur_radius"
    const val KEY_SCRIM_ALPHA = "shibo_applib_scrim_alpha"
    const val KEY_ICON_RADIUS_MODE = "shibo_applib_icon_radius" // 0 = iOS squircle, 1 = system original
    const val ACTION_PROBE = "com.shibo.applibrary.PROBE"
    const val PROBE_PERMISSION = "com.shibo.applibrary.permission.PROBE"
    const val LAUNCHER = "com.bbk.launcher2"
    const val ACTION_REFRESH = "com.shibo.applibrary.ACTION_REFRESH"

    data class Snapshot(
        val enabled: Boolean = true,
        val blurRadius: Int = 92,
        val scrimAlpha: Int = 36,
        val iosSquircleIcons: Boolean = true
    )

    fun read(context: Context): Snapshot {
        val cr = context.contentResolver
        return runCatching {
            Snapshot(
                enabled = Settings.System.getInt(cr, KEY_ENABLED, 1) != 0,
                blurRadius = Settings.System.getInt(cr, KEY_BLUR_RADIUS, 92).coerceIn(0, 150),
                scrimAlpha = Settings.System.getInt(cr, KEY_SCRIM_ALPHA, 36).coerceIn(10, 160),
                iosSquircleIcons = Settings.System.getInt(cr, KEY_ICON_RADIUS_MODE, 0) == 0
            )
        }.getOrDefault(Snapshot())
    }

    fun write(context: Context, snapshot: Snapshot): Boolean {
        val cr = context.contentResolver
        return runCatching {
            Settings.System.putInt(cr, KEY_ENABLED, if (snapshot.enabled) 1 else 0)
            Settings.System.putInt(cr, KEY_BLUR_RADIUS, snapshot.blurRadius)
            Settings.System.putInt(cr, KEY_SCRIM_ALPHA, snapshot.scrimAlpha)
            Settings.System.putInt(cr, KEY_ICON_RADIUS_MODE, if (snapshot.iosSquircleIcons) 0 else 1)
            true
        }.getOrDefault(false)
    }
}
