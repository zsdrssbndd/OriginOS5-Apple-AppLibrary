package com.shibo.applibrary

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.shibo.applibrary.config.AppLibraryConfig
import com.shibo.applibrary.ui.AppLibraryOverlayView

class PreviewActivity : AppCompatActivity() {

    private lateinit var overlayView: AppLibraryOverlayView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val cfg = AppLibraryConfig.read(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val lp = window.attributes
                lp.blurBehindRadius = cfg.blurRadius
                window.attributes = lp
                window.setBackgroundBlurRadius(cfg.blurRadius)
            }
        }

        overlayView = AppLibraryOverlayView(this) {
            finish()
        }.apply {
            applyConfig(cfg)
            reloadAppsAsync()
        }
        setContentView(overlayView)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!overlayView.handleBackPress()) {
            super.onBackPressed()
        }
    }
}
