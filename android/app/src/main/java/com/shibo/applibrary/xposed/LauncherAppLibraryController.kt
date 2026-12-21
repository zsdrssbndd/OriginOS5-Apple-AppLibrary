package com.shibo.applibrary.xposed

import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.shibo.applibrary.config.AppLibraryConfig
import com.shibo.applibrary.ui.AppLibraryOverlayView
import com.shibo.applibrary.ui.IosStyleUtils
import kotlin.math.abs

/**
 * Attaches an authentic iOS App Library to com.bbk.launcher2's DragLayer with 1:1 finger tracking,
 * hardware SurfaceFlinger wallpaper blur, spring-like cubic-bezier settle curves, and Android 15 back support.
 */
class LauncherAppLibraryController(
    private val activity: Activity,
    private val dragLayer: ViewGroup,
    private val workspace: ViewGroup,
    private val hotseat: View?
) {
    companion object {
        private const val TAG = "AppleAppLibrary"
        // iOS-like crisp spring-deceleration curve
        private val IOS_SETTLE_INTERPOLATOR = PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f)
    }

    private val density = activity.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
    private val rightEdgeGuardPx = IosStyleUtils.dpF(activity, 26f)
    private val topEdgeGuardPx = IosStyleUtils.dpF(activity, 36f)
    private val bottomEdgeGuardPx = IosStyleUtils.dpF(activity, 36f)

    private var config = AppLibraryConfig.read(activity)
    private val overlayView: AppLibraryOverlayView

    private var progress = 0f // 0f = closed (Home Screen), 1f = open (App Library)
    private var settleAnimator: ValueAnimator? = null

    private var downX = 0f
    private var downY = 0f
    private var dragStartX = 0f
    private var canStartOpen = false
    private var isDraggingOpen = false
    private var canStartClose = false
    private var isDraggingClose = false
    private var velocityTracker: VelocityTracker? = null

    private var backCallbackRegistered = false
    private val backCallback: OnBackInvokedCallback? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            OnBackInvokedCallback { handleBackPress() }
        } else null

    private var receiverRegistered = false
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            config = AppLibraryConfig.read(activity)
            overlayView.applyConfig(config)
            overlayView.reloadAppsAsync()
        }
    }

    init {
        overlayView = AppLibraryOverlayView(activity) {
            // Smoothly close after launching an app so returning home feels crisp
            dragLayer.postDelayed({ closeImmediate() }, 280L)
        }.apply {
            visibility = View.GONE
            elevation = IosStyleUtils.dpF(activity, 24f)
            applyConfig(config)
        }

        dragLayer.addView(
            overlayView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        overlayView.reloadAppsAsync()
        registerReceivers()
        Log.i(TAG, "Attached Apple App Library to OriginOS DragLayer")
    }

    fun isOpenOrOpening(): Boolean = progress > 0.001f || isDraggingOpen || isDraggingClose

    fun onLauncherResume() {
        config = AppLibraryConfig.read(activity)
        overlayView.applyConfig(config)
        if (!config.enabled && progress > 0f) {
            closeImmediate()
        }
    }

    fun onLauncherNewIntent() {
        if (progress > 0f) {
            animateTo(0f)
        }
    }

    fun onLauncherDestroy() {
        unregisterBackCallback()
        if (receiverRegistered) {
            runCatching { activity.unregisterReceiver(packageReceiver) }
            receiverRegistered = false
        }
        velocityTracker?.recycle()
        velocityTracker = null
    }

    fun handleBackPress(): Boolean {
        if (progress <= 0.01f) return false
        if (overlayView.handleBackPress()) {
            return true
        }
        animateTo(0f)
        return true
    }

    /**
     * Called from hooked DragLayer.dispatchTouchEvent(ev).
     * Returns true if we consumed the event, false to let OriginOS DragLayer handle it normally.
     */
    fun onDragLayerDispatchTouchEvent(ev: MotionEvent, dispatchSuper: (MotionEvent) -> Boolean): Boolean {
        val screenW = dragLayer.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val screenH = dragLayer.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels

        // Case 1: App Library is OPEN (progress >= 0.99f)
        if (progress >= 0.99f && !isDraggingOpen) {
            return handleTouchWhileOpen(ev, screenW)
        }

        // Case 2: Currently animating settle
        if (settleAnimator?.isRunning == true && !isDraggingOpen && !isDraggingClose) {
            return true
        }

        // Case 3: App Library is CLOSED (progress == 0f) or mid-open drag
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                isDraggingOpen = false
                config = AppLibraryConfig.read(activity)
                canStartOpen = config.enabled &&
                    downX < screenW - rightEdgeGuardPx &&
                    downY > topEdgeGuardPx &&
                    downY < screenH - bottomEdgeGuardPx &&
                    isOnRightmostHomeScreen()
                if (canStartOpen) {
                    resetVelocityTracker(ev)
                }
                return false // Let DragLayer receive ACTION_DOWN normally
            }

            MotionEvent.ACTION_MOVE -> {
                if (!canStartOpen && !isDraggingOpen) return false
                velocityTracker?.addMovement(ev)

                val dx = ev.rawX - downX
                val dy = ev.rawY - downY

                if (!isDraggingOpen) {
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                        canStartOpen = false
                        recycleVelocityTracker()
                        return false
                    }
                    if (dx > touchSlop) {
                        canStartOpen = false
                        recycleVelocityTracker()
                        return false
                    }
                    if (dx < -touchSlop && abs(dx) > abs(dy) * 1.15f) {
                        // Lock into 1:1 open gesture!
                        isDraggingOpen = true
                        dragStartX = ev.rawX
                        cancelSuperTouch(ev, dispatchSuper)
                        overlayView.applyConfig(config)
                        if (overlayView.visibility != View.VISIBLE) {
                            overlayView.visibility = View.VISIBLE
                            overlayView.bringToFront()
                        }
                    } else {
                        return false
                    }
                }

                val newProgress = ((dragStartX - ev.rawX) / screenW.toFloat()).coerceIn(0f, 1f)
                applyProgress(newProgress, screenW)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isDraggingOpen) {
                    canStartOpen = false
                    recycleVelocityTracker()
                    return false
                }
                isDraggingOpen = false
                canStartOpen = false
                val vx = computeVelocityX()
                recycleVelocityTracker()
                val shouldOpen = progress > 0.24f || vx < -550f * density
                animateTo(if (shouldOpen) 1f else 0f)
                return true
            }
        }
        return false
    }

    private fun handleTouchWhileOpen(ev: MotionEvent, screenW: Int): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                isDraggingClose = false
                canStartClose = !overlayView.isInSubMode() && downX > rightEdgeGuardPx
                if (canStartClose) {
                    resetVelocityTracker(ev)
                }
                overlayView.dispatchTouchEvent(ev)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                if (canStartClose && !isDraggingClose) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                        canStartClose = false
                    } else if (dx > touchSlop && abs(dx) > abs(dy) * 1.25f) {
                        isDraggingClose = true
                        dragStartX = ev.rawX
                        val cancelEv = MotionEvent.obtain(ev).apply {
                            action = MotionEvent.ACTION_CANCEL
                        }
                        overlayView.dispatchTouchEvent(cancelEv)
                        cancelEv.recycle()
                    }
                }

                if (isDraggingClose) {
                    val dragRight = (ev.rawX - dragStartX).coerceAtLeast(0f)
                    val newProgress = (1f - dragRight / screenW.toFloat()).coerceIn(0f, 1f)
                    applyProgress(newProgress, screenW)
                    return true
                }

                overlayView.dispatchTouchEvent(ev)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDraggingClose) {
                    isDraggingClose = false
                    canStartClose = false
                    val vx = computeVelocityX()
                    recycleVelocityTracker()
                    val shouldClose = progress < 0.76f || vx > 550f * density
                    animateTo(if (shouldClose) 0f else 1f)
                    return true
                }
                canStartClose = false
                recycleVelocityTracker()
                overlayView.dispatchTouchEvent(ev)
                return true
            }

            else -> {
                overlayView.dispatchTouchEvent(ev)
                return true
            }
        }
    }

    private fun isOnRightmostHomeScreen(): Boolean {
        if (workspace.visibility != View.VISIBLE || workspace.alpha < 0.9f) return false
        if (workspace.scaleX < 0.95f || workspace.scaleY < 0.95f) return false
        val count = workspace.childCount
        if (count <= 0) return false

        // Make sure no popup folder or edit overlay is currently open in DragLayer
        for (i in 0 until dragLayer.childCount) {
            val child = dragLayer.getChildAt(i)
            if (child === workspace || child === hotseat || child === overlayView) continue
            if (child.visibility == View.VISIBLE && child.alpha > 0.1f) {
                val cls = child.javaClass.name
                if (cls.contains("Folder", ignoreCase = true) ||
                    cls.contains("Popup", ignoreCase = true) ||
                    cls.contains("Edit", ignoreCase = true) ||
                    cls.contains("GlobalSearch", ignoreCase = true)
                ) {
                    return false
                }
            }
        }

        val lastPage = workspace.getChildAt(count - 1) ?: return false
        val lastLeft = lastPage.left
        val scrollX = workspace.scrollX

        // Check by scrollX (most reliable across OriginOS PagedView variants)
        if (scrollX >= lastLeft - IosStyleUtils.dp(activity, 18f)) {
            return true
        }

        // Secondary check via reflection on getCurrentPage()
        val currentPage = runCatching {
            val m = workspace.javaClass.getMethod("getCurrentPage")
            (m.invoke(workspace) as? Int) ?: -1
        }.getOrDefault(-1)

        return currentPage == count - 1 && scrollX >= lastLeft - IosStyleUtils.dp(activity, 48f)
    }

    private fun applyProgress(p: Float, screenW: Int) {
        progress = p.coerceIn(0f, 1f)
        val homeTx = -progress * screenW
        workspace.translationX = homeTx
        hotseat?.translationX = homeTx

        // Subtle iOS fade on hotseat & workspace as App Library slides in
        val homeAlpha = (1f - progress * 0.35f).coerceIn(0f, 1f)
        workspace.alpha = homeAlpha
        hotseat?.alpha = (1f - progress * 1.15f).coerceIn(0f, 1f)

        overlayView.visibility = if (progress > 0.001f) View.VISIBLE else View.GONE
        overlayView.translationX = (1f - progress) * screenW
        overlayView.alpha = (0.35f + progress * 0.65f).coerceIn(0f, 1f)

        // Real-time GPU hardware wallpaper blur via SurfaceFlinger (Android 12+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurPx = (progress * config.blurRadius).toInt().coerceAtLeast(0)
            runCatching {
                val w = activity.window ?: return@runCatching
                if (blurPx > 0) {
                    w.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                } else {
                    w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                }
                val lp = w.attributes
                if (lp.blurBehindRadius != blurPx) {
                    lp.blurBehindRadius = blurPx
                    w.attributes = lp
                }
            }
        }
    }

    private fun animateTo(target: Float) {
        settleAnimator?.cancel()
        val screenW = dragLayer.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val start = progress
        if (abs(target - start) < 0.001f) {
            finishSettle(target, screenW)
            return
        }
        val duration = (220L + (abs(target - start) * 140f).toLong()).coerceIn(180L, 340L)
        settleAnimator = ValueAnimator.ofFloat(start, target).apply {
            this.duration = duration
            interpolator = IOS_SETTLE_INTERPOLATOR
            addUpdateListener { anim ->
                applyProgress(anim.animatedValue as Float, screenW)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    finishSettle(target, screenW)
                }
            })
            start()
        }
    }

    private fun finishSettle(target: Float, screenW: Int) {
        applyProgress(target, screenW)
        if (target >= 0.99f) {
            registerBackCallback()
        } else {
            unregisterBackCallback()
            workspace.translationX = 0f
            workspace.alpha = 1f
            hotseat?.translationX = 0f
            hotseat?.alpha = 1f
            overlayView.resetToGridImmediate()
            overlayView.visibility = View.GONE
        }
    }

    private fun closeImmediate() {
        settleAnimator?.cancel()
        val screenW = dragLayer.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        finishSettle(0f, screenW)
    }

    private fun cancelSuperTouch(ev: MotionEvent, dispatchSuper: (MotionEvent) -> Boolean) {
        val cancelEv = MotionEvent.obtain(ev).apply {
            action = MotionEvent.ACTION_CANCEL
        }
        runCatching { dispatchSuper(cancelEv) }
        cancelEv.recycle()
    }

    private fun resetVelocityTracker(ev: MotionEvent) {
        velocityTracker?.recycle()
        velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
    }

    private fun computeVelocityX(): Float {
        val vt = velocityTracker ?: return 0f
        vt.computeCurrentVelocity(1000)
        return vt.xVelocity
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun registerBackCallback() {
        val cb = backCallback ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !backCallbackRegistered) {
            runCatching {
                activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                    cb
                )
                backCallbackRegistered = true
            }
        }
    }

    private fun unregisterBackCallback() {
        val cb = backCallback ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backCallbackRegistered) {
            runCatching {
                activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
            }
            backCallbackRegistered = false
        }
    }

    private fun registerReceivers() {
        if (receiverRegistered) return
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val refreshFilter = IntentFilter(AppLibraryConfig.ACTION_REFRESH)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.registerReceiver(packageReceiver, pkgFilter, Context.RECEIVER_EXPORTED)
                activity.registerReceiver(packageReceiver, refreshFilter, Context.RECEIVER_EXPORTED)
            } else {
                activity.registerReceiver(packageReceiver, pkgFilter)
                activity.registerReceiver(packageReceiver, refreshFilter)
            }
            receiverRegistered = true
        }
    }
}
