package com.shibo.applibrary.xposed

import android.app.Activity
import android.content.Intent
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.util.WeakHashMap

/**
 * Modern libxposed API 101 module for OriginOS 5 (com.bbk.launcher2).
 */
class AppLibraryHook : XposedModule() {

    companion object {
        private const val TAG = "AppleAppLibrary"
        private const val SELF_PKG = "com.shibo.applibrary"
        private const val LAUNCHER_PKG = "com.bbk.launcher2"
        private const val LAUNCHER_ACTIVITY = "com.bbk.launcher2.Launcher"
        private const val DRAG_LAYER_CLASS = "com.bbk.launcher2.ui.DragLayer"
    }

    private val controllers = WeakHashMap<Activity, LauncherAppLibraryController>()
    private val dragLayerControllers = WeakHashMap<ViewGroup, LauncherAppLibraryController>()

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        when (param.packageName) {
            SELF_PKG -> hookSelfStatus(param.classLoader)
            LAUNCHER_PKG -> hookOriginOsLauncher(param.classLoader)
        }
    }

    private fun hookSelfStatus(cl: ClassLoader) {
        runCatching {
            val cls = cl.loadClass("com.shibo.applibrary.MainActivity")
            val m = cls.getDeclaredMethod("isModuleActivated")
            hook(m).intercept { true }
        }.onFailure {
            Log.e(TAG, "Failed to hook self activation check", it)
        }
    }

    private fun hookOriginOsLauncher(cl: ClassLoader) {
        Log.i(TAG, "Hooking OriginOS Launcher ($LAUNCHER_PKG)")

        // 1. Hook Activity.onResume to attach controller to com.bbk.launcher2.Launcher
        runCatching {
            val onResume = Activity::class.java.getDeclaredMethod("onResume")
            hook(onResume).intercept { chain ->
                val result = chain.proceed()
                val act = chain.thisObject as? Activity
                if (act != null && act.javaClass.name == LAUNCHER_ACTIVITY) {
                    val ctrl = ensureController(act)
                    ctrl?.onLauncherResume()
                }
                result
            }
        }.onFailure { Log.e(TAG, "Hook onResume failed", it) }

        // 2. Hook Activity.onNewIntent so pressing Home closes App Library
        runCatching {
            val onNewIntent = Activity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java)
            hook(onNewIntent).intercept { chain ->
                val act = chain.thisObject as? Activity
                if (act != null && act.javaClass.name == LAUNCHER_ACTIVITY) {
                    controllers[act]?.onLauncherNewIntent()
                }
                chain.proceed()
            }
        }.onFailure { Log.e(TAG, "Hook onNewIntent failed", it) }

        // 3. Hook Activity.onBackPressed + Activity.dispatchKeyEvent + onUserLeaveHint for rock-solid dismissal
        runCatching {
            val onBackPressed = Activity::class.java.getDeclaredMethod("onBackPressed")
            hook(onBackPressed).intercept { chain ->
                val act = chain.thisObject as? Activity
                if (act != null && act.javaClass.name == LAUNCHER_ACTIVITY) {
                    val handled = controllers[act]?.handleBackPress() == true
                    if (handled) return@intercept null
                }
                chain.proceed()
            }
        }.onFailure { Log.e(TAG, "Hook onBackPressed failed", it) }

        runCatching {
            val dispatchKey = Activity::class.java.getDeclaredMethod("dispatchKeyEvent", KeyEvent::class.java)
            hook(dispatchKey).intercept { chain ->
                val act = chain.thisObject as? Activity
                val ev = chain.args.firstOrNull() as? KeyEvent
                if (act != null && ev != null && act.javaClass.name == LAUNCHER_ACTIVITY) {
                    if (controllers[act]?.handleKeyEvent(ev) == true) {
                        return@intercept true
                    }
                }
                chain.proceed()
            }
        }.onFailure { Log.e(TAG, "Hook dispatchKeyEvent failed", it) }

        runCatching {
            val onUserLeaveHint = Activity::class.java.getDeclaredMethod("onUserLeaveHint")
            hook(onUserLeaveHint).intercept { chain ->
                val act = chain.thisObject as? Activity
                if (act != null && act.javaClass.name == LAUNCHER_ACTIVITY) {
                    controllers[act]?.onLauncherUserLeaveHint()
                }
                chain.proceed()
            }
        }.onFailure { Log.e(TAG, "Hook onUserLeaveHint failed", it) }

        // 4. Hook Activity.onDestroy for clean teardown
        runCatching {
            val onDestroy = Activity::class.java.getDeclaredMethod("onDestroy")
            hook(onDestroy).intercept { chain ->
                val act = chain.thisObject as? Activity
                if (act != null && act.javaClass.name == LAUNCHER_ACTIVITY) {
                    controllers.remove(act)?.onLauncherDestroy()
                }
                chain.proceed()
            }
        }.onFailure { Log.e(TAG, "Hook onDestroy failed", it) }

        // 5. Hook DragLayer.dispatchTouchEvent for 1:1 rightmost swipe gesture
        runCatching {
            val dragLayerCls = cl.loadClass(DRAG_LAYER_CLASS)
            val dispatchTouch = findMethodInHierarchy(dragLayerCls, "dispatchTouchEvent", MotionEvent::class.java)
            if (dispatchTouch != null) {
                hook(dispatchTouch).intercept { chain ->
                    val dl = chain.thisObject as? ViewGroup
                    val ev = chain.args.firstOrNull() as? MotionEvent
                    val ctrl = if (dl != null) dragLayerControllers[dl] else null
                    if (ctrl != null && ev != null) {
                        val consumed = ctrl.onDragLayerDispatchTouchEvent(ev) { syntheticEv ->
                            (chain.proceed(arrayOf(syntheticEv)) as? Boolean) ?: false
                        }
                        if (consumed) return@intercept true
                    }
                    chain.proceed()
                }
                Log.i(TAG, "Successfully hooked DragLayer.dispatchTouchEvent on ${dispatchTouch.declaringClass.name}")
            } else {
                Log.e(TAG, "Could not locate dispatchTouchEvent on $DRAG_LAYER_CLASS")
            }
        }.onFailure { Log.e(TAG, "Hook DragLayer.dispatchTouchEvent failed", it) }
    }

    private fun ensureController(act: Activity): LauncherAppLibraryController? {
        controllers[act]?.let { return it }
        val decor = act.window?.decorView as? ViewGroup ?: return null
        val dragLayer = findViewByClassName(decor, DRAG_LAYER_CLASS) as? ViewGroup ?: return null
        val workspace = findViewByClassName(dragLayer, "com.bbk.launcher2.ui.Workspace") as? ViewGroup ?: return null
        val hotseat = findViewByClassName(dragLayer, "com.bbk.launcher2.ui.hotseat.Hotseat")
        val pageIndicator = findViewByIdName(dragLayer, "workspace_indicator")
            ?: findViewByClassName(dragLayer, "com.bbk.launcher2.ui.indicator.SliderIndicator")

        val ctrl = LauncherAppLibraryController(act, dragLayer, workspace, hotseat, pageIndicator)
        controllers[act] = ctrl
        dragLayerControllers[dragLayer] = ctrl
        return ctrl
    }

    private fun findViewByIdName(root: View, idName: String): View? {
        val id = root.resources.getIdentifier(idName, "id", LAUNCHER_PKG)
        if (id != 0) root.findViewById<View>(id)?.let { return it }
        return null
    }

    private fun findViewByClassName(root: View, targetClassName: String): View? {
        if (root.javaClass.name == targetClassName) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findViewByClassName(root.getChildAt(i), targetClassName)
                if (found != null) return found
            }
        }
        return null
    }

    private fun findMethodInHierarchy(cls: Class<*>, name: String, vararg paramTypes: Class<*>): java.lang.reflect.Method? {
        var cur: Class<*>? = cls
        while (cur != null) {
            runCatching { return cur.getDeclaredMethod(name, *paramTypes) }
            cur = cur.superclass
        }
        return null
    }
}
