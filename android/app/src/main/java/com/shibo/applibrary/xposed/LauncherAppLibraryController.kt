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
import com.shibo.applibrary.ui.GlassSpring
import com.shibo.applibrary.ui.LibraryMotion
import com.shibo.applibrary.config.AppLibraryConfig
import com.shibo.applibrary.ui.AppLibraryOverlayView
import com.shibo.applibrary.ui.IosStyleUtils
import kotlin.math.abs

/** Coordinates the OriginOS workspace, Dock and interactive rightmost page. */
class LauncherAppLibraryController(
    private val activity: Activity,
    private val dragLayer: ViewGroup,
    private val workspace: ViewGroup,
    private val hotseat: View?,
    private val pageIndicator: View? = null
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
    private val settleSpring = GlassSpring(dragLayer, 0f) {
        applyProgress(it, dragLayer.width.coerceAtLeast(1))
    }
    private var dragOrigin = 0f
    private var interruptedTarget: Float? = null
    private var handingOffToHome = false
    private var ignoreUntilDown = false
    private var restoredBlur = 0
    private var hadBlurFlag = false
    private var ownsBlur = false
    private var destroyed = false
    private val dismissAfterLaunch = Runnable { if (!destroyed) closeImmediate() }

    private var downX = 0f
    private var downY = 0f
    private var dragStartX = 0f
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

    private val probe = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != AppLibraryConfig.ACTION_PROBE || !isOrderedBroadcast ||
                destroyed || !overlayView.isAttachedToWindow) return
            resultCode = com.shibo.applibrary.BuildConfig.VERSION_CODE
            resultData = if (config.enabled) "enabled" else "disabled"
        }
    }
    private var receiverRegistered = false
    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) {
            if (isOpenOrOpening() || ownsBlur) closeImmediate() else resetDesktopTransforms()
        }
    }
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_WALLPAPER_CHANGED) {
                overlayView.preparePageBackdrop(changed = true)
                return
            }
            refreshConfig()
            overlayView.reloadAppsAsync()
        }
    }

    init {
        overlayView = AppLibraryOverlayView(activity, attachBackdrop = false) {
            dragLayer.removeCallbacks(dismissAfterLaunch)
            dragLayer.postDelayed(dismissAfterLaunch, 260L)
        }.apply {
            visibility = View.INVISIBLE
            elevation = IosStyleUtils.dpF(activity, 24f)
            applyConfig(config)
        }

        ensureBackdropBelowWorkspace()
        dragLayer.addView(
            overlayView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        overlayView.addOnAttachStateChangeListener(attachListener)
        overlayView.preparePageBackdrop()
        overlayView.reloadAppsAsync()
        registerReceivers()
        Log.i(TAG, "Attached Liquid Glass Apple App Library to OriginOS DragLayer")
    }

    fun isOpenOrOpening(): Boolean = progress > 0f || settleSpring.running || isDraggingOpen || isDraggingClose

    private fun refreshConfig() {
        val oldRadius = config.blurRadius
        config = AppLibraryConfig.read(activity)
        overlayView.applyConfig(config)
        if (oldRadius != config.blurRadius) overlayView.preparePageBackdrop()
    }

    fun onLauncherResume() {
        refreshConfig()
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
            dragLayer.removeCallbacks(dismissAfterLaunch)
            dragLayer.postDelayed(dismissAfterLaunch, 200L)
        }
    }

    fun onLauncherDestroy() {
        destroyed = true
        dragLayer.removeCallbacks(dismissAfterLaunch)
        overlayView.removeOnAttachStateChangeListener(attachListener)
        if (isOpenOrOpening() || ownsBlur) closeImmediate() else resetDesktopTransforms()
        settleSpring.cancel()
        overlayView.dispose()
        (overlayView.pageBackdropView.parent as? ViewGroup)?.removeView(overlayView.pageBackdropView)
        (overlayView.parent as? ViewGroup)?.removeView(overlayView)
        unregisterBackCallback()
        runCatching { activity.unregisterReceiver(probe) }
        if (receiverRegistered) {
            runCatching { activity.unregisterReceiver(packageReceiver) }
            receiverRegistered = false
        }
        velocityTracker?.recycle()
        velocityTracker = null
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!isOpenOrOpening()) return false
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                handleBackPress()
            }
            return true
        }
        return false
    }

    fun handleBackPress(): Boolean {
        if (!isOpenOrOpening()) return false
        // The system can deliver Back before the touch stream's terminal event.
        ignoreUntilDown = true
        clearGesture()
        if (settleSpring.running && settleSpring.target == 0f) return true
        if (overlayView.handleBackPress()) {
            return true
        }
        animateTo(0f, 0f)
        return true
    }

    fun onDragLayerDispatchTouchEvent(ev: MotionEvent, dispatchSuper: (MotionEvent) -> Boolean): Boolean {
        val screenW = dragLayer.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        val screenH = dragLayer.height.takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels

        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            // A fresh stream supersedes even a drag whose CANCEL never arrived.
            if (isDraggingOpen || isDraggingClose) {
                animateTo(interruptedTarget ?: if (isDraggingOpen) 0f else 1f, 0f)
            }
            clearGesture()
            ignoreUntilDown = false
            dragLayer.removeCallbacks(dismissAfterLaunch)
            if (settleSpring.running && LibraryMotion.canHandOffToHome(
                    settleSpring.target, progress, ev.x, screenW, touchSlop)) {
                // Let the real DOWN reach DragLayer. A second right swipe now scrolls
                // home normally, even if the old spring finishes halfway through it.
                handingOffToHome = true
            } else if (settleSpring.running) {
                // Keep the animation and its cleanup callback alive until a real reversal.
                interruptedTarget = settleSpring.target
                downX = ev.rawX
                downY = ev.rawY
                resetVelocityTracker(ev)
                return true
            }
        }
        if (ignoreUntilDown) return true

        val opening = isDraggingOpen
        val captured = opening || isDraggingClose || interruptedTarget != null
        if (ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN || ev.pointerCount > 1) {
            if (captured) {
                val target = interruptedTarget ?: if (opening) 0f else 1f
                clearGesture()
                ignoreUntilDown = true
                animateTo(target, 0f)
                return true
            }
            canStartOpen = false
            canStartClose = false
        }
        if (subModeSwipeConsumed) {
            if (ev.actionMasked == MotionEvent.ACTION_UP && ev.rawX - downX > touchSlop * 3) {
                overlayView.handleBackPress()
            }
            if (ev.actionMasked != MotionEvent.ACTION_MOVE) {
                clearGesture()
                ignoreUntilDown = true
            }
            return true
        }
        val open = !handingOffToHome && !captured && progress > .001f
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                if (open) {
                    canStartClose = true
                    resetVelocityTracker(ev)
                    overlayView.dispatchTouchEvent(ev)
                    return true
                }
                // Config is refreshed on resume and ACTION_REFRESH, outside the touch path.
                canStartOpen = config.enabled && downX < screenW - rightEdgeGuardPx &&
                    downY > topEdgeGuardPx && downY < screenH - bottomEdgeGuardPx &&
                    (handingOffToHome || isOnRightmostHomeScreen())
                if (canStartOpen) resetVelocityTracker(ev)
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (!isDraggingOpen && !isDraggingClose) {
                    val pending = interruptedTarget
                    val interrupted = pending != null
                    if (pending != null && !LibraryMotion.reverses(pending, dx, dy, touchSlop)) {
                        return true
                    }
                    val intended = interrupted || (canStartClose && dx > 0) || (canStartOpen && dx < 0)
                    if (!interrupted && (abs(dy) > touchSlop && abs(dy) > abs(dx) ||
                            abs(dx) > touchSlop && !intended ||
                            ev.eventTime - ev.downTime > ViewConfiguration.getLongPressTimeout())) {
                        canStartOpen = false
                        canStartClose = false
                    }
                    if (intended && (interrupted || canStartClose || canStartOpen) &&
                        abs(dx) > touchSlop && abs(dx) > 1.2f * abs(dy)) {
                        if (!interrupted) {
                            if (open) {
                                cancelSuperTouch(ev, overlayView::dispatchTouchEvent)
                                if (overlayView.isInSubMode()) {
                                    subModeSwipeConsumed = true
                                    return true
                                }
                            } else {
                                cancelSuperTouch(ev, dispatchSuper)
                                if (handingOffToHome) {
                                    settleSpring.cancel()
                                    handingOffToHome = false
                                }
                                ensureBackdropBelowWorkspace()
                                if (dragLayer.getChildAt(dragLayer.childCount - 1) !== overlayView) {
                                    overlayView.bringToFront()
                                }
                            }
                        }
                        if (interrupted) settleSpring.cancel()
                        dragStartX = downX + if (dx > 0) touchSlop else -touchSlop
                        dragOrigin = progress
                        isDraggingOpen = !open && !interrupted
                        isDraggingClose = !isDraggingOpen
                    }
                }
                if (isDraggingOpen || isDraggingClose) {
                    applyProgress(LibraryMotion.drag(dragOrigin, ev.rawX - dragStartX, screenW), screenW)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (captured) {
                    velocityTracker?.addMovement(ev)
                    val origin = interruptedTarget ?: if (opening) 0f else 1f
                    val dragged = isDraggingOpen || isDraggingClose
                    if (!dragged) {
                        clearGesture()
                        return true
                    }
                    val cancelled = ev.actionMasked == MotionEvent.ACTION_CANCEL
                    val velocity = if (cancelled) 0f else -computeVelocityX() / screenW
                    val target = LibraryMotion.destination(progress, velocity, origin, cancelled)
                    clearGesture()
                    animateTo(target, velocity)
                    return true
                }
                clearGesture()
            }
        }
        if (open) overlayView.dispatchTouchEvent(ev)
        return open || captured
    }

    private fun clearGesture() {
        canStartOpen = false
        canStartClose = false
        isDraggingOpen = false
        isDraggingClose = false
        subModeSwipeConsumed = false
        interruptedTarget = null
        handingOffToHome = false
        recycleVelocityTracker()
    }

    private fun isOnRightmostHomeScreen(): Boolean {
        if (workspace.visibility != View.VISIBLE || workspace.alpha < 0.9f) return false
        if (workspace.scaleX < 0.95f || workspace.scaleY < 0.95f) return false
        val count = workspace.childCount
        if (count <= 0) return false

        for (i in 0 until dragLayer.childCount) {
            val child = dragLayer.getChildAt(i)
            if (child === workspace || child === hotseat || child === pageIndicator ||
                child === overlayView || child === overlayView.pageBackdropView) continue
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

    private fun ensureBackdropBelowWorkspace() {
        val backdrop = overlayView.pageBackdropView
        val workspaceIdx = dragLayer.indexOfChild(workspace)
        val backdropIdx = dragLayer.indexOfChild(backdrop)
        val targetIdx = if (workspaceIdx >= 0) workspaceIdx else 0
        if (backdropIdx < 0) {
            (backdrop.parent as? ViewGroup)?.removeView(backdrop)
            dragLayer.addView(
                backdrop,
                targetIdx,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        } else if (workspaceIdx >= 0 && backdropIdx > workspaceIdx) {
            dragLayer.removeView(backdrop)
            dragLayer.addView(backdrop, workspaceIdx)
        }
    }

    private fun resetDesktopTransforms() {
        workspace.translationX = 0f
        workspace.scaleX = 1f
        workspace.scaleY = 1f
        workspace.alpha = 1f
        hotseat?.apply {
            translationX = 0f
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
        }
        pageIndicator?.translationX = 0f
    }

    private fun applyProgress(p: Float, screenW: Int) {
        progress = p.coerceIn(0f, 1f)
        val depth = LibraryMotion.smooth(progress)
        if (progress <= 0f) {
            resetDesktopTransforms()
        } else {
            val offset = LibraryMotion.desktopOffset(progress, screenW)
            workspace.translationX = offset
            workspace.scaleX = 1f
            workspace.scaleY = 1f
            workspace.alpha = 1f
            hotseat?.apply {
                translationX = offset
                scaleX = 1f
                scaleY = 1f
                alpha = 1f
            }
            pageIndicator?.translationX = offset
        }
        overlayView.visibility = if (progress > 0f) View.VISIBLE else View.INVISIBLE
        overlayView.updatePageProgress(progress, screenW)
        // Live or unavailable wallpaper still uses the platform blur. If the cache
        // arrived mid-gesture, restore any borrowed window attributes exactly once.
        val useWindowBlur = !overlayView.hasPageBackdrop && config.blurRadius > 0
        if (!useWindowBlur && !ownsBlur) return
        runCatching {
            val window = activity.window
            val lp = window.attributes
            val flag = android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            if (!ownsBlur) {
                if (progress <= 0f) return@runCatching
                hadBlurFlag = lp.flags and flag != 0
                restoredBlur = lp.blurBehindRadius
                ownsBlur = true
            }
            // Restore the original window flags when blur reaches zero, not on the last frame.
            val radius = if (useWindowBlur) (depth * config.blurRadius).toInt() else 0
            val enabled = radius > 0
            val blur = if (enabled) radius else restoredBlur
            val flags = if (enabled || hadBlurFlag) lp.flags or flag else lp.flags and flag.inv()
            if (flags != lp.flags || lp.blurBehindRadius != blur) {
                lp.flags = flags
                lp.blurBehindRadius = blur
                window.attributes = lp
            }
            if (progress <= 0f || !useWindowBlur) ownsBlur = false
        }
    }

    private fun animateTo(target: Float, startProgressVelocity: Float) {
        clearGesture()
        if (settleSpring.running && settleSpring.target == target) return
        val velocity = if (settleSpring.running) settleSpring.velocity else startProgressVelocity
        settleSpring.release(progress, velocity, target) {
            finishSettle(target, dragLayer.width.coerceAtLeast(1))
        }
    }

    private fun finishSettle(target: Float, screenW: Int) {
        // GlassSpring has already rendered the exact endpoint on normal completion.
        if (progress != target || (target == 0f && ownsBlur)) applyProgress(target, screenW)
        if (target >= 0.99f) {
            registerBackCallback()
            overlayView.invalidateAllLiquidGlass()
        } else {
            unregisterBackCallback()
            resetDesktopTransforms()
            overlayView.resetToGridImmediate()
            overlayView.visibility = View.INVISIBLE
            overlayView.pageBackdropView.visibility = View.INVISIBLE
        }
    }

    private fun closeImmediate() {
        settleSpring.cancel()
        clearGesture()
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
        runCatching {
            activity.registerReceiver(probe, IntentFilter(AppLibraryConfig.ACTION_PROBE),
                AppLibraryConfig.PROBE_PERMISSION, null, Context.RECEIVER_EXPORTED)
        }.onFailure { Log.w(TAG, "Launcher status registration failed", it) }
        val pkgFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        val refreshFilter = IntentFilter(AppLibraryConfig.ACTION_REFRESH).apply {
            addAction(Intent.ACTION_WALLPAPER_CHANGED)
            addAction(Intent.ACTION_USER_UNLOCKED)
            addAction(Intent.ACTION_EXTERNAL_APPLICATIONS_AVAILABLE)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.registerReceiver(packageReceiver, pkgFilter, Context.RECEIVER_EXPORTED)
                activity.registerReceiver(packageReceiver, refreshFilter, AppLibraryConfig.PROBE_PERMISSION,
                    null, Context.RECEIVER_EXPORTED)
            } else {
                activity.registerReceiver(packageReceiver, pkgFilter)
                activity.registerReceiver(packageReceiver, refreshFilter)
            }
            receiverRegistered = true
        }
    }
}
