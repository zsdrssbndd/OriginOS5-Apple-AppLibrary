package com.shibo.applibrary.xposed

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.shibo.applibrary.config.AppLibraryConfig
import com.shibo.applibrary.ui.AppLibraryOverlayView
import com.shibo.applibrary.ui.IosStyleUtils
import kotlin.math.abs

/**
 * Attaches an authentic iOS 26/27 Liquid Glass App Library to com.bbk.launcher2's DragLayer with:
 * - 1:1 finger tracking + velocity-seeded SpringAnimation physics
 * - Hardware SurfaceFlinger FLAG_BLUR_BEHIND wallpaper blur
 * - Rock-solid back / swipe-right dismissal from anywhere (including sub-modes & Android 15 edge back)
 */
class LauncherAppLibraryController(
    private val activity: Activity,
    private val dragLayer: ViewGroup,
    private val workspace: ViewGroup,
    private val hotseat: View?
) {
    companion object {
        private const val TAG = "AppleAppLibrary"
    }

    private val density = activity.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
    private val rightEdgeGuardPx = IosStyleUtils.dpF(activity, 24f)
    private val topEdgeGuardPx = IosStyleUtils.dpF(activity, 36f)
    private val bottomEdgeGuardPx = IosStyleUtils.dpF(activity, 32f)

    private var config = AppLibraryConfig.read(activity)
    private val overlayView: AppLibraryOverlayView

    private var progress = 0f // 0f = closed (Home Screen), 1f = open (App Library)
    private var settleSpring: SpringAnimation? = null

    private var downX = 0f
    private var downY = 0f
    private var dragStartX = 0f
    private var closeDragDirection = 0 // +1 = swipe right, -1 = swipe left
    private var canStartOpen = false
    private var isDraggingOpen = false
    private var canStartClose = false
    private var isDraggingClose = false
    private var subModeSwipeConsumed = false
    private var velocityTracker: VelocityTracker? = null

    private val statusBarHeightPx: Int
        get() {
            val resId = activity.resources.getIdentifier("status_bar_height", "dimen", "android")
            return if (resId > 0) activity.resources.getDimensionPixelSize(resId) else IosStyleUtils.dp(activity, 34f)
        }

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
            dragLayer.postDelayed({ closeImmediate() }, 260L)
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
        Log.i(TAG, "Attached Liquid Glass Apple App Library to OriginOS DragLayer")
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
            animateTo(0f, 0f)
        }
    }

    fun onLauncherUserLeaveHint() {
        if (progress > 0f) {
            dragLayer.postDelayed({ closeImmediate() }, 200L)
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

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (progress <= 0.01f) return false
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) {
                handleBackPress()
            }
            return true
        }
        return false
    }

    fun handleBackPress(): Boolean {
        if (progress <= 0.01f) return false
        if (overlayView.handleBackPress()) {
            return true
        }
        animateTo(0f, 0f)
        return true
    }

    fun onDragLayerDispatchTouchEvent(ev: MotionEvent, dispatchSuper: (MotionEvent) -> Boolean): Boolean {
        val screenW = dragLayer.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val screenH = dragLayer.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels

        // If user touches mid-spring settle, grab control cleanly
        if (settleSpring?.isRunning == true && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            settleSpring?.cancel()
            if (progress > 0.5f) {
                applyProgress(1f, screenW)
            } else {
                finishSettle(0f, screenW)
            }
        }

        // Case 1: App Library is OPEN or currently being dragged closed (NEVER fall through mid-close!)
        if (isDraggingClose || subModeSwipeConsumed || (progress >= 0.02f && !isDraggingOpen)) {
            return handleTouchWhileOpen(ev, screenW)
        }

        // Case 2: App Library is CLOSED (progress == 0f) or mid-open drag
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
                return false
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
                val shouldOpen = progress > 0.22f || vx < -480f * density
                val progressVel = (-vx / screenW.toFloat())
                animateTo(if (shouldOpen) 1f else 0f, progressVel)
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
                closeDragDirection = 0
                subModeSwipeConsumed = false
                // Allow swiping left OR right from anywhere on screen to dismiss back to status bar!
                canStartClose = true
                resetVelocityTracker(ev)
                overlayView.dispatchTouchEvent(ev)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                if (canStartClose && !isDraggingClose && !subModeSwipeConsumed) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                        canStartClose = false
                    } else if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.2f) {
                        val cancelEv = MotionEvent.obtain(ev).apply {
                            action = MotionEvent.ACTION_CANCEL
                        }
                        overlayView.dispatchTouchEvent(cancelEv)
                        cancelEv.recycle()

                        if (overlayView.isInSubMode()) {
                            subModeSwipeConsumed = true
                            canStartClose = false
                            overlayView.handleBackPress()
                            return true
                        } else {
                            isDraggingClose = true
                            dragStartX = ev.rawX
                            closeDragDirection = if (dx >= 0f) 1 else -1
                        }
                    }
                }

                if (subModeSwipeConsumed) return true

                if (isDraggingClose) {
                    val signedDelta = (ev.rawX - dragStartX) * closeDragDirection
                    val dragDist = signedDelta.coerceAtLeast(0f)
                    val newProgress = (1f - dragDist / (screenW * 0.68f)).coerceIn(0f, 1f)
                    applyProgress(newProgress, screenW)
                    return true
                }

                overlayView.dispatchTouchEvent(ev)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (subModeSwipeConsumed) {
                    subModeSwipeConsumed = false
                    canStartClose = false
                    recycleVelocityTracker()
                    return true
                }
                if (isDraggingClose) {
                    val dir = closeDragDirection
                    isDraggingClose = false
                    canStartClose = false
                    closeDragDirection = 0
                    val vx = computeVelocityX() * dir
                    recycleVelocityTracker()
                    val shouldClose = progress < 0.78f || vx > 380f * density
                    val progressVel = (-vx / (screenW * 0.68f))
                    animateTo(if (shouldClose) 0f else 1f, progressVel)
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

        if (scrollX >= lastLeft - IosStyleUtils.dp(activity, 18f)) {
            return true
        }

        val currentPage = runCatching {
            val m = workspace.javaClass.getMethod("getCurrentPage")
            (m.invoke(workspace) as? Int) ?: -1
        }.getOrDefault(-1)

        return currentPage == count - 1 && scrollX >= lastLeft - IosStyleUtils.dp(activity, 48f)
    }

    private fun applyProgress(p: Float, screenW: Int) {
        progress = p.coerceIn(0f, 1f)
        val screenH = dragLayer.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels

        // Home screen smoothly recedes behind blurred wallpaper
        val homeScale = 1f - progress * 0.055f
        workspace.translationX = 0f
        workspace.scaleX = homeScale
        workspace.scaleY = homeScale
        workspace.alpha = (1f - progress * 0.72f).coerceIn(0f, 1f)

        // Bottom Dock (Hotseat) gently dips & fades as pods bloom out of it
        hotseat?.translationX = 0f
        hotseat?.scaleX = 1f - progress * 0.04f
        hotseat?.scaleY = 1f - progress * 0.04f
        hotseat?.alpha = (1f - progress * 1.15f).coerceIn(0f, 1f)

        // Anchor point at bottom Dock (right-of-center of Hotseat, matching iPadOS 27 Dock App Library!)
        val dockOriginX = screenW * 0.74f
        val dockOriginY = if (hotseat != null && hotseat.height > 0) {
            hotseat.top + hotseat.height * 0.48f
        } else {
            screenH - IosStyleUtils.dpF(activity, 56f)
        }

        overlayView.visibility = if (progress > 0.002f) View.VISIBLE else View.GONE
        overlayView.scaleX = 1f
        overlayView.scaleY = 1f
        overlayView.translationX = 0f
        overlayView.translationY = 0f
        overlayView.alpha = 1f
        overlayView.updateDockCascadeProgress(progress, dockOriginX, dockOriginY)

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

    /**
     * Velocity-seeded iOS SpringAnimation settle (smooth, natural momentum on flicks).
     */
    private fun animateTo(target: Float, startProgressVelocity: Float) {
        settleSpring?.cancel()
        val screenW = dragLayer.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        if (abs(target - progress) < 0.002f) {
            finishSettle(target, screenW)
            return
        }

        // Scale progress to 0..1000 so SpringAnimation's minVisibleChange = 1f is silky smooth
        val holder = FloatValueHolder(progress * 1000f)
        settleSpring = SpringAnimation(holder).apply {
            spring = SpringForce(target * 1000f).apply {
                dampingRatio = 0.86f
                stiffness = 380f
            }
            setStartVelocity((startProgressVelocity * 1000f).coerceIn(-4500f, 4500f))
            addUpdateListener { _, value, _ ->
                applyProgress((value / 1000f).coerceIn(0f, 1f), screenW)
            }
            addEndListener { _, canceled, _, _ ->
                if (!canceled) {
                    finishSettle(target, screenW)
                }
            }
            start()
        }
    }

    private fun finishSettle(target: Float, screenW: Int) {
        applyProgress(target, screenW)
        if (target >= 0.99f) {
            registerBackCallback()
            overlayView.invalidateAllLiquidGlass()
        } else {
            unregisterBackCallback()
            workspace.translationX = 0f
            workspace.scaleX = 1f
            workspace.scaleY = 1f
            workspace.alpha = 1f
            hotseat?.translationX = 0f
            hotseat?.scaleX = 1f
            hotseat?.scaleY = 1f
            hotseat?.alpha = 1f
            overlayView.scaleX = 1f
            overlayView.scaleY = 1f
            overlayView.translationX = 0f
            overlayView.translationY = 0f
            overlayView.resetToGridImmediate()
            overlayView.visibility = View.GONE
        }
    }

    private fun closeImmediate() {
        settleSpring?.cancel()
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
