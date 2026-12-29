package com.shibo.applibrary

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.VelocityTracker
import com.shibo.applibrary.ui.GlassSpring
import com.shibo.applibrary.ui.LibraryMotion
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
    private var page = 0f
    private var startPage = 0f
    private var drag = false
    private var eligible = false
    private var dismissing = false
    private var tracker: VelocityTracker? = null
    private lateinit var motion: GlassSpring

    private fun renderPage(value: Float) {
        page = value.coerceIn(0f, 1f)
        val w = overlayView.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        overlayView.updatePageProgress(page, w)
    }

    private fun settle(target: Float, velocity: Float = 0f) {
        dismissing = target == 0f
        motion.release(page, velocity, target) {
            if (target == 0f && !isFinishing) finish()
        }
    }

    private fun back() {
        if (!dismissing && !overlayView.handleBackPress()) settle(0f)
    }

    private val backCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        OnBackInvokedCallback { back() }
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
            preparePageBackdrop()
            reloadAppsAsync()
        }
        setContentView(overlayView)
        motion = GlassSpring(overlayView, 0f, ::renderPage)
        renderPage(0f)
        overlayView.post { if (!isDestroyed && !isFinishing && !dismissing) settle(1f) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCallback != null) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                backCallback
            )
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (dismissing) return true
        val width = overlayView.width.coerceAtLeast(1)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (drag) settle(1f)
                downX = ev.rawX
                downY = ev.rawY
                drag = false
                eligible = true
                tracker?.recycle()
                tracker = VelocityTracker.obtain().apply { addMovement(ev) }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                eligible = false
                if (drag) {
                    settle(1f)
                    drag = false
                }
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(ev)
                val dx = ev.rawX - downX
                val dy = abs(ev.rawY - downY)
                if (!drag && (dy > touchSlop && dy > abs(dx) || dx < -touchSlop)) eligible = false
                if (eligible && !drag && dx > touchSlop && dx > dy * 1.2f) {
                    val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    drag = true
                    startPage = page
                    motion.cancel()
                }
                if (drag && !overlayView.isInSubMode()) {
                    renderPage(LibraryMotion.drag(startPage, dx - touchSlop, width))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracker?.addMovement(ev)
                tracker?.computeCurrentVelocity(1000)
                val velocity = -(tracker?.xVelocity ?: 0f) / width
                tracker?.recycle()
                tracker = null
                if (drag) {
                    drag = false
                    val cancelled = ev.actionMasked == MotionEvent.ACTION_CANCEL
                    if (overlayView.isInSubMode()) {
                        if (!cancelled && ev.rawX - downX > touchSlop * 3) overlayView.handleBackPress()
                        if (page < 1f) settle(1f)
                    } else {
                        settle(LibraryMotion.destination(page, velocity, 1f, cancelled), if (cancelled) 0f else velocity)
                    }
                    return true
                }
            }
        }
        return drag || super.dispatchTouchEvent(ev)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) back()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        motion.cancel()
        tracker?.recycle()
        overlayView.dispose()
        val cb = backCallback
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && cb != null) {
            runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb) }
        }
        super.onDestroy()
    }
}
