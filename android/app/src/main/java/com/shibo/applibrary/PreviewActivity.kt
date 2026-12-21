package com.shibo.applibrary

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.shibo.applibrary.config.AppLibraryConfig
import com.shibo.applibrary.ui.AppLibraryOverlayView
import kotlin.math.abs

class PreviewActivity : AppCompatActivity() {

    private lateinit var overlayView: AppLibraryOverlayView
    private var downX = 0f
    private var downY = 0f
    private var touchSlop = 0

    private val backCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        OnBackInvokedCallback {
            if (!overlayView.handleBackPress()) {
                finish()
            }
        }
    } else null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCallback != null) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                backCallback
            )
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (dx > touchSlop * 4 && abs(dx) > abs(dy) * 1.4f) {
                    if (!overlayView.handleBackPress()) {
                        finish()
                    }
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            if (!overlayView.handleBackPress()) {
                finish()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        val cb = backCallback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && cb != null) {
            runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb) }
        }
        super.onDestroy()
    }
}
