package com.shibo.applibrary.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import com.shibo.applibrary.config.AppLibraryConfig
import com.shibo.applibrary.model.AppCategoryEngine
import com.shibo.applibrary.model.AppCategoryPod
import com.shibo.applibrary.model.AppEntry
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Full-screen iOS 26/27 Liquid Glass App Library view (100% programmatic, safe inside com.bbk.launcher2 DragLayer).
 */
class AppLibraryOverlayView(
    context: Context,
    private val onAppLaunched: (() -> Unit)? = null
) : FrameLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var config = AppLibraryConfig.read(context)
    private var allApps: List<AppEntry> = emptyList()
    private var pods: List<AppCategoryPod> = emptyList()
    private val podViews = ArrayList<AppLibraryPodView>()

    // Background scrim
    private val scrimView: View

    // Layer 1: Main 2-column Liquid Glass pod grid + full-pill Liquid Glass search capsule
    private val gridLayer: LinearLayout
    private val searchCapsuleGlass: LiquidGlassFrameLayout
    private val podScrollView: ScrollView
    private val podGridContainer: LinearLayout

    // Layer 2: Expanded category folder (4-column grid + large title, shared-pivot spring zoom)
    private val expandedLayer: FrameLayout
    private val expandedTitleView: TextView
    private val expandedGridContainer: LinearLayout
    private val expandedScrollView: ScrollView
    private var isExpandedOpen = false
    private var expandedPivotX = 0f
    private var expandedPivotY = 0f

    // Layer 3: Search + A-Z alphabetical list
    private val searchLayer: FrameLayout
    private val activeSearchGlass: LiquidGlassFrameLayout
    private val searchEditText: EditText
    private val clearSearchBtn: ImageView
    private val alphaScrollView: ScrollView
    private val alphaListContainer: LinearLayout
    private val sectionHeaderViews = LinkedHashMap<Char, View>()
    private var isSearchMode = false

    // Layer 4: Haptic Touch context menu
    private val contextMenuLayer: FrameLayout
    private var isContextMenuOpen = false

    // Pull-down to open A-Z list tracking
    private var pullStartY = 0f
    private var pullStartX = 0f
    private var pullTriggered = false

    private val statusBarHeightPx: Int
        get() {
            val resId = resources.getIdentifier("status_bar_height", "dimen", "android")
            return if (resId > 0) resources.getDimensionPixelSize(resId) else IosStyleUtils.dp(context, 34f)
        }

    private val navBarHeightPx: Int
        get() {
            val resId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
            return if (resId > 0) resources.getDimensionPixelSize(resId) else IosStyleUtils.dp(context, 28f)
        }

    init {
        isClickable = true
        isFocusable = true
        clipChildren = false
        clipToPadding = false

        // 0. Frosted backdrop tint scrim (pairs with hardware FLAG_BLUR_BEHIND on OriginOS 5)
        scrimView = View(context).apply {
            setBackgroundColor(Color.argb(config.scrimAlpha, 12, 14, 22))
        }
        addView(scrimView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 1. Main Grid Layer
        gridLayer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, statusBarHeightPx + IosStyleUtils.dp(context, 18f), 0, 0)
            clipChildren = true
            clipToPadding = true
        }

        // Top iOS 26/27 Full-Pill Liquid Glass Search Capsule
        searchCapsuleGlass = LiquidGlassFrameLayout(
            context = context,
            cornerRadiusDp = 24f,
            refractionHeightDp = 16f,
            refractionAmountDp = 28f,
            chromaticAberration = 0.58f,
            tintAlpha = 0.16f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(context, 48f)
            ).apply {
                leftMargin = IosStyleUtils.dp(context, 18f)
                rightMargin = IosStyleUtils.dp(context, 18f)
                bottomMargin = IosStyleUtils.dp(context, 14f)
            }
            IosStyleUtils.attachPressBounce(this, 0.96f)
            setOnClickListener {
                IosStyleUtils.performTapHaptic(this)
                enterSearchMode(showKeyboard = true)
            }
        }

        val capsuleInner = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        val capsuleIcon = ImageView(context).apply {
            setImageDrawable(IosStyleUtils.createSearchIconDrawable(context))
            layoutParams = LinearLayout.LayoutParams(
                IosStyleUtils.dp(context, 17f),
                IosStyleUtils.dp(context, 17f)
            ).apply {
                rightMargin = IosStyleUtils.dp(context, 7f)
            }
        }
        val capsuleHint = TextView(context).apply {
            text = "App 资源库"
            setTextColor(Color.argb(230, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setShadowLayer(4f, 0f, 1f, Color.argb(80, 0, 0, 0))
        }
        capsuleInner.addView(capsuleIcon)
        capsuleInner.addView(capsuleHint)
        searchCapsuleGlass.addView(capsuleInner)
        gridLayer.addView(searchCapsuleGlass)

        // Scrollable 2-Column Liquid Glass Category Pods
        podGridContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(
                IosStyleUtils.dp(context, 18f),
                IosStyleUtils.dp(context, 4f),
                IosStyleUtils.dp(context, 18f),
                navBarHeightPx + IosStyleUtils.dp(context, 40f)
            )
        }

        podScrollView = object : ScrollView(context) {
            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                handlePullDownToSearch(ev)
                return super.onInterceptTouchEvent(ev)
            }

            override fun onTouchEvent(ev: MotionEvent): Boolean {
                handlePullDownToSearch(ev)
                return super.onTouchEvent(ev)
            }

            override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
                super.onScrollChanged(l, t, oldl, oldt)
                // Keep real-time Liquid Glass wallpaper refraction synced with scroll position!
                invalidateAllLiquidGlass()
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            clipChildren = true
            clipToPadding = true
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(IosStyleUtils.dp(context, 18f))
            addView(
                podGridContainer,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )
        }
        gridLayer.addView(
            podScrollView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        addView(gridLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 2. Expanded Category Folder Layer
        expandedLayer = FrameLayout(context).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.argb(66, 8, 10, 18))
            setOnClickListener { closeExpandedFolder() }
        }

        val expandedContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                IosStyleUtils.dp(context, 22f),
                statusBarHeightPx + IosStyleUtils.dp(context, 30f),
                IosStyleUtils.dp(context, 22f),
                navBarHeightPx + IosStyleUtils.dp(context, 28f)
            )
            setOnClickListener { closeExpandedFolder() }
        }

        expandedTitleView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 31f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, Color.argb(95, 0, 0, 0))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = IosStyleUtils.dp(context, 22f)
                leftMargin = IosStyleUtils.dp(context, 4f)
            }
        }
        expandedContent.addView(expandedTitleView)

        expandedGridContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        expandedScrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            addView(
                expandedGridContainer,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )
        }
        expandedContent.addView(
            expandedScrollView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        expandedLayer.addView(expandedContent, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(expandedLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 3. Search + A-Z Alphabetical List Layer
        searchLayer = FrameLayout(context).apply {
            visibility = View.GONE
            alpha = 0f
            setBackgroundColor(Color.argb(84, 10, 12, 20))
        }

        val searchRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, statusBarHeightPx + IosStyleUtils.dp(context, 18f), 0, 0)
        }

        val searchTopRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(context, 48f)
            ).apply {
                leftMargin = IosStyleUtils.dp(context, 18f)
                rightMargin = IosStyleUtils.dp(context, 16f)
                bottomMargin = IosStyleUtils.dp(context, 10f)
            }
        }

        activeSearchGlass = LiquidGlassFrameLayout(
            context = context,
            cornerRadiusDp = 24f,
            refractionHeightDp = 12f,
            refractionAmountDp = 18f,
            chromaticAberration = 0.28f,
            tintAlpha = 0.28f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
        }

        val activeCapsuleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(IosStyleUtils.dp(context, 14f), 0, IosStyleUtils.dp(context, 10f), 0)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        val activeSearchIcon = ImageView(context).apply {
            setImageDrawable(IosStyleUtils.createSearchIconDrawable(context))
            layoutParams = LinearLayout.LayoutParams(
                IosStyleUtils.dp(context, 16f),
                IosStyleUtils.dp(context, 16f)
            ).apply {
                rightMargin = IosStyleUtils.dp(context, 8f)
            }
        }

        searchEditText = EditText(context).apply {
            hint = "App 资源库"
            setHintTextColor(Color.argb(180, 255, 255, 255))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val q = s?.toString().orEmpty()
                    clearSearchBtn.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                    rebuildAlphabetList(q)
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }

        clearSearchBtn = ImageView(context).apply {
            setImageDrawable(IosStyleUtils.createClearIconDrawable(context))
            visibility = View.GONE
            setPadding(IosStyleUtils.dp(context, 4f), IosStyleUtils.dp(context, 4f), IosStyleUtils.dp(context, 4f), IosStyleUtils.dp(context, 4f))
            layoutParams = LinearLayout.LayoutParams(
                IosStyleUtils.dp(context, 26f),
                IosStyleUtils.dp(context, 26f)
            )
            setOnClickListener {
                searchEditText.setText("")
            }
        }

        activeCapsuleRow.addView(activeSearchIcon)
        activeCapsuleRow.addView(searchEditText)
        activeCapsuleRow.addView(clearSearchBtn)
        activeSearchGlass.addView(activeCapsuleRow)

        val cancelBtn = TextView(context).apply {
            text = "取消"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(IosStyleUtils.dp(context, 12f), 0, IosStyleUtils.dp(context, 2f), 0)
            gravity = Gravity.CENTER
            setOnClickListener {
                IosStyleUtils.performTapHaptic(this)
                exitSearchMode()
            }
        }

        searchTopRow.addView(activeSearchGlass)
        searchTopRow.addView(cancelBtn)
        searchRoot.addView(searchTopRow)

        // List + right-side A-Z index bar container
        val listFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        alphaListContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                IosStyleUtils.dp(context, 20f),
                IosStyleUtils.dp(context, 4f),
                IosStyleUtils.dp(context, 32f),
                navBarHeightPx + IosStyleUtils.dp(context, 40f)
            )
        }

        alphaScrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            addView(
                alphaListContainer,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )
        }
        listFrame.addView(alphaScrollView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val indexBar = IosAlphabetIndexView(context) { letter ->
            scrollToAlphabetSection(letter)
        }
        listFrame.addView(
            indexBar,
            LayoutParams(IosStyleUtils.dp(context, 24f), LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                topMargin = IosStyleUtils.dp(context, 14f)
                bottomMargin = navBarHeightPx + IosStyleUtils.dp(context, 24f)
                rightMargin = IosStyleUtils.dp(context, 3f)
            }
        )

        searchRoot.addView(listFrame)
        searchLayer.addView(searchRoot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(searchLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 4. Context Menu Layer (Haptic Touch)
        contextMenuLayer = FrameLayout(context).apply {
            visibility = View.GONE
            setBackgroundColor(Color.argb(120, 0, 0, 0))
            setOnClickListener { dismissContextMenu() }
        }
        addView(contextMenuLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun applyConfig(newConfig: AppLibraryConfig.Snapshot) {
        val iconStyleChanged = newConfig.iosSquircleIcons != config.iosSquircleIcons
        config = newConfig
        scrimView.setBackgroundColor(Color.argb(config.scrimAlpha, 12, 14, 22))
        if (iconStyleChanged && pods.isNotEmpty()) {
            rebuildPodGrid()
        }
    }

    /**
     * Authentic iPadOS 27 / iOS 27 bottom-Dock ribbon cascade animation:
     * Each Liquid Glass pod blooms upward in a staggered curved trail from the bottom Dock (Hotseat)
     * and swoops right back down into the bottom Dock when closing.
     */
    fun updateDockCascadeProgress(progress: Float, dockOriginX: Float, dockOriginY: Float) {
        val p = progress.coerceIn(0f, 1f)
        gridLayer.scaleX = 1f
        gridLayer.scaleY = 1f
        // Disable clipping during Dock fountain cascade so pods swoop all the way into the bottom Dock;
        // re-enable when settled open so scrolling never overlaps the top search capsule!
        val settledOpen = p >= 0.995f
        podScrollView.clipChildren = settledOpen
        podScrollView.clipToPadding = settledOpen
        gridLayer.clipChildren = settledOpen

        // Background scrim fades in smoothly with progress
        scrimView.alpha = p

        // Top search capsule fades & glides in cleanly as pods arrive
        val searchT = ((p - 0.18f) / 0.82f).coerceIn(0f, 1f)
        searchCapsuleGlass.alpha = searchT
        searchCapsuleGlass.translationY = -IosStyleUtils.dpF(context, 22f) * (1f - searchT)
        searchCapsuleGlass.scaleX = 0.88f + 0.12f * searchT
        searchCapsuleGlass.scaleY = 0.88f + 0.12f * searchT

        val scrollY = podScrollView.scrollY
        val arcPx = IosStyleUtils.dpF(context, 34f)
        val gridTopOffset = podScrollView.top.toFloat()

        for (index in podViews.indices) {
            val pv = podViews[index]
            if (p >= 0.998f) {
                pv.translationX = 0f
                pv.translationY = 0f
                pv.scaleX = 1f
                pv.scaleY = 1f
                pv.alpha = 1f
                continue
            }

            // Stagger first 8 visible pods into a diagonal fountain ribbon trail
            val stagger = (index.coerceAtMost(7) * 0.042f)
            val localT = ((p - stagger) / (1f - stagger)).coerceIn(0f, 1f)
            val inv = 1f - localT

            // Compute resting center of this pod on screen
            val rowView = pv.parent as? View
            val restCenterX = pv.left + pv.width * 0.5f + (rowView?.left ?: 0)
            val restCenterY = gridTopOffset + (rowView?.top ?: 0) + pv.top + pv.height * 0.5f - scrollY

            val dx = dockOriginX - restCenterX
            val dy = dockOriginY - restCenterY
            val curveX = kotlin.math.sin(localT * Math.PI).toFloat() * arcPx * (if (index % 2 == 0) -0.6f else 0.9f)

            pv.translationX = dx * inv + curveX * inv
            pv.translationY = dy * inv
            val podScale = 0.14f + 0.86f * localT
            pv.scaleX = podScale
            pv.scaleY = podScale
            pv.alpha = (localT * 1.9f).coerceIn(0f, 1f)
        }

        invalidateAllLiquidGlass()
    }

    fun invalidateAllLiquidGlass() {
        searchCapsuleGlass.invalidate()
        if (isSearchMode) activeSearchGlass.invalidate()
        for (pv in podViews) {
            pv.invalidateGlass()
        }
    }

    fun reloadAppsAsync() {
        executor.execute {
            // Warm up Liquid Glass blurred wallpaper cache on background thread
            LiquidGlassBackdropCache.getWallpaperBitmap(context)
            val loaded = runCatching { AppCategoryEngine.loadAllApps(context) }
                .onFailure { android.util.Log.e("AppleAppLibrary", "loadAllApps failed", it) }
                .getOrDefault(emptyList())
            val builtPods = AppCategoryEngine.buildCategoryPods(loaded)
            android.util.Log.i("AppleAppLibrary", "Loaded ${loaded.size} apps into ${builtPods.size} pods")
            mainHandler.post {
                allApps = loaded
                pods = builtPods
                rebuildPodGrid()
                if (isSearchMode) {
                    rebuildAlphabetList(searchEditText.text?.toString().orEmpty())
                }
            }
        }
    }

    fun isInSubMode(): Boolean = isExpandedOpen || isSearchMode || isContextMenuOpen

    fun handleBackPress(): Boolean {
        if (isContextMenuOpen) {
            dismissContextMenu()
            return true
        }
        if (isExpandedOpen) {
            closeExpandedFolder()
            return true
        }
        if (isSearchMode) {
            exitSearchMode()
            return true
        }
        return false
    }

    fun resetToGridImmediate() {
        hideKeyboard()
        if (isContextMenuOpen) {
            contextMenuLayer.removeAllViews()
            contextMenuLayer.visibility = View.GONE
            isContextMenuOpen = false
        }
        if (isExpandedOpen) {
            expandedLayer.visibility = View.GONE
            expandedLayer.alpha = 0f
            isExpandedOpen = false
        }
        if (isSearchMode) {
            searchEditText.setText("")
            searchLayer.visibility = View.GONE
            searchLayer.alpha = 0f
            isSearchMode = false
        }
        gridLayer.visibility = View.VISIBLE
        gridLayer.alpha = 1f
        gridLayer.scaleX = 1f
        gridLayer.scaleY = 1f
        podScrollView.scrollTo(0, 0)
    }

    private fun handlePullDownToSearch(ev: MotionEvent) {
        if (isSearchMode || isExpandedOpen || isContextMenuOpen) return
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pullStartY = ev.rawY
                pullStartX = ev.rawX
                pullTriggered = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!pullTriggered && podScrollView.scrollY == 0) {
                    val dy = ev.rawY - pullStartY
                    val dx = abs(ev.rawX - pullStartX)
                    if (dy > IosStyleUtils.dp(context, 52f) && dy > dx * 1.5f) {
                        pullTriggered = true
                        IosStyleUtils.performTapHaptic(this)
                        enterSearchMode(showKeyboard = false)
                    }
                }
            }
        }
    }

    private fun rebuildPodGrid() {
        podGridContainer.removeAllViews()
        podViews.clear()

        val screenW = resources.displayMetrics.widthPixels
        val sidePad = IosStyleUtils.dp(context, 18f)
        val colGap = IosStyleUtils.dp(context, 18f)
        val rowGap = IosStyleUtils.dp(context, 22f)
        val podSize = ((screenW - sidePad * 2 - colGap) / 2f).toInt().coerceAtLeast(IosStyleUtils.dp(context, 120f))

        var i = 0
        while (i < pods.size) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.START
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = rowGap
                }
            }

            val leftPod = AppLibraryPodView(
                context = context,
                pod = pods[i],
                podSizePx = podSize,
                iosSquircleIcons = config.iosSquircleIcons,
                onAppClick = { entry, _ -> launchApp(entry) },
                onAppLongClick = { entry, anchor -> showContextMenu(entry, anchor) },
                onExpandPod = { pod, anchor -> openExpandedFolder(pod, anchor) }
            )
            podViews.add(leftPod)
            row.addView(leftPod)

            if (i + 1 < pods.size) {
                val rightPod = AppLibraryPodView(
                    context = context,
                    pod = pods[i + 1],
                    podSizePx = podSize,
                    iosSquircleIcons = config.iosSquircleIcons,
                    onAppClick = { entry, _ -> launchApp(entry) },
                    onAppLongClick = { entry, anchor -> showContextMenu(entry, anchor) },
                    onExpandPod = { pod, anchor -> openExpandedFolder(pod, anchor) }
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        leftMargin = colGap
                    }
                }
                podViews.add(rightPod)
                row.addView(rightPod)
            }

            podGridContainer.addView(row)
            i += 2
        }
    }

    private fun openExpandedFolder(pod: AppCategoryPod, anchorPodView: View) {
        if (isExpandedOpen) return
        isExpandedOpen = true
        expandedTitleView.text = pod.title
        expandedGridContainer.removeAllViews()
        expandedScrollView.scrollTo(0, 0)

        // Compute exact shared-pivot center of the tapped pod for iOS zoom-out-of-pod animation
        val myLoc = IntArray(2)
        val anchorLoc = IntArray(2)
        getLocationOnScreen(myLoc)
        anchorPodView.getLocationOnScreen(anchorLoc)
        expandedPivotX = (anchorLoc[0] - myLoc[0] + anchorPodView.width * 0.5f)
            .coerceIn(0f, width.toFloat().coerceAtLeast(1f))
        expandedPivotY = (anchorLoc[1] - myLoc[1] + anchorPodView.height * 0.5f)
            .coerceIn(0f, height.toFloat().coerceAtLeast(1f))

        val cols = 4
        val screenW = resources.displayMetrics.widthPixels
        val contentW = screenW - IosStyleUtils.dp(context, 44f)
        val cellW = contentW / cols
        val iconSize = IosStyleUtils.dp(context, 52f).coerceAtMost(cellW - IosStyleUtils.dp(context, 18f))

        var idx = 0
        var rowIndex = 0
        while (idx < pod.apps.size) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = IosStyleUtils.dp(context, 20f)
                }
                // Subtle staggered spring entrance per row
                alpha = 0f
                translationY = IosStyleUtils.dpF(context, 18f)
            }
            for (c in 0 until cols) {
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                if (idx < pod.apps.size) {
                    val entry = pod.apps[idx]
                    val iconView = ImageView(context).apply {
                        setImageDrawable(entry.icon)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
                        if (config.iosSquircleIcons) {
                            IosStyleUtils.applyIosIconShape(this, 0.235f)
                        }
                        IosStyleUtils.attachPressBounce(this, 0.87f)
                        setOnClickListener {
                            IosStyleUtils.performTapHaptic(this)
                            launchApp(entry)
                        }
                        setOnLongClickListener {
                            IosStyleUtils.performLongPressHaptic(this)
                            showContextMenu(entry, this)
                            true
                        }
                    }
                    val labelView = TextView(context).apply {
                        text = entry.label
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setShadowLayer(4f, 0f, 1.5f, Color.argb(120, 0, 0, 0))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            topMargin = IosStyleUtils.dp(context, 6f)
                            leftMargin = IosStyleUtils.dp(context, 2f)
                            rightMargin = IosStyleUtils.dp(context, 2f)
                        }
                    }
                    cell.addView(iconView)
                    cell.addView(labelView)
                }
                row.addView(cell)
                idx++
            }
            expandedGridContainer.addView(row)
            val delay = (rowIndex * 26L).coerceAtMost(140L)
            row.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(240)
                .setInterpolator(DecelerateInterpolator(2.2f))
                .start()
            rowIndex++
        }

        // Shared-pivot iOS Spring Zoom from the tapped pod
        expandedLayer.visibility = View.VISIBLE
        expandedLayer.pivotX = expandedPivotX
        expandedLayer.pivotY = expandedPivotY
        expandedLayer.scaleX = 0.45f
        expandedLayer.scaleY = 0.45f
        expandedLayer.alpha = 0f

        gridLayer.animate().cancel()
        gridLayer.animate()
            .alpha(0f)
            .scaleX(0.90f)
            .scaleY(0.90f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()

        expandedLayer.animate().cancel()
        expandedLayer.animate()
            .alpha(1f)
            .setDuration(200)
            .start()
        IosStyleUtils.springScale(expandedLayer, 1f, damping = 0.80f, stiffness = 430f)
    }

    private fun closeExpandedFolder() {
        if (!isExpandedOpen) return
        isExpandedOpen = false

        expandedLayer.pivotX = expandedPivotX
        expandedLayer.pivotY = expandedPivotY
        expandedLayer.animate().cancel()
        expandedLayer.animate()
            .alpha(0f)
            .scaleX(0.50f)
            .scaleY(0.50f)
            .setDuration(210)
            .setInterpolator(DecelerateInterpolator(2.2f))
            .withEndAction {
                expandedLayer.visibility = View.GONE
                expandedLayer.scaleX = 1f
                expandedLayer.scaleY = 1f
            }
            .start()

        gridLayer.animate().cancel()
        gridLayer.animate()
            .alpha(1f)
            .setDuration(210)
            .start()
        IosStyleUtils.springScale(gridLayer, 1f, damping = 0.82f, stiffness = 440f)
    }

    private fun enterSearchMode(showKeyboard: Boolean) {
        if (isSearchMode) return
        isSearchMode = true
        searchEditText.setText("")
        rebuildAlphabetList("")
        alphaScrollView.scrollTo(0, 0)

        searchLayer.visibility = View.VISIBLE
        searchLayer.alpha = 0f
        searchLayer.translationY = IosStyleUtils.dpF(context, 28f)

        gridLayer.animate().cancel()
        gridLayer.animate()
            .alpha(0f)
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(190)
            .start()

        searchLayer.animate().cancel()
        searchLayer.animate()
            .alpha(1f)
            .setDuration(200)
            .withEndAction {
                activeSearchGlass.invalidate()
                if (showKeyboard) {
                    searchEditText.requestFocus()
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(searchEditText, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            .start()

        SpringAnimation(searchLayer, DynamicAnimation.TRANSLATION_Y, 0f).apply {
            spring.dampingRatio = 0.82f
            spring.stiffness = 440f
            start()
        }
    }

    private fun exitSearchMode() {
        if (!isSearchMode) return
        isSearchMode = false
        hideKeyboard()
        searchEditText.clearFocus()

        searchLayer.animate().cancel()
        searchLayer.animate()
            .alpha(0f)
            .translationY(IosStyleUtils.dpF(context, 22f))
            .setDuration(190)
            .setInterpolator(DecelerateInterpolator(2f))
            .withEndAction {
                searchLayer.visibility = View.GONE
                searchEditText.setText("")
            }
            .start()

        gridLayer.animate().cancel()
        gridLayer.animate()
            .alpha(1f)
            .setDuration(200)
            .start()
        IosStyleUtils.springScale(gridLayer, 1f, damping = 0.82f, stiffness = 440f)
    }

    private fun rebuildAlphabetList(query: String) {
        alphaListContainer.removeAllViews()
        sectionHeaderViews.clear()

        val filtered = if (query.isBlank()) allApps else allApps.filter { it.matchesQuery(query) }
        if (filtered.isEmpty()) {
            val emptyTv = TextView(context).apply {
                text = "无匹配结果"
                setTextColor(Color.argb(175, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                gravity = Gravity.CENTER
                setPadding(0, IosStyleUtils.dp(context, 60f), 0, 0)
            }
            alphaListContainer.addView(emptyTv)
            return
        }

        val showHeaders = query.isBlank()
        var currentLetter: Char? = null

        for (entry in filtered) {
            if (showHeaders && entry.sectionLetter != currentLetter) {
                currentLetter = entry.sectionLetter
                val header = TextView(context).apply {
                    text = currentLetter.toString()
                    setTextColor(Color.argb(185, 255, 255, 255))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    setPadding(
                        IosStyleUtils.dp(context, 4f),
                        IosStyleUtils.dp(context, 14f),
                        0,
                        IosStyleUtils.dp(context, 6f)
                    )
                }
                sectionHeaderViews[currentLetter] = header
                alphaListContainer.addView(header)
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, IosStyleUtils.dp(context, 8f), 0, IosStyleUtils.dp(context, 8f))
                setOnClickListener {
                    IosStyleUtils.performTapHaptic(this)
                    hideKeyboard()
                    launchApp(entry)
                }
                setOnLongClickListener {
                    IosStyleUtils.performLongPressHaptic(this)
                    hideKeyboard()
                    showContextMenu(entry, this)
                    true
                }
            }

            val iconSize = IosStyleUtils.dp(context, 38f)
            val icon = ImageView(context).apply {
                setImageDrawable(entry.icon)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                    rightMargin = IosStyleUtils.dp(context, 14f)
                }
                if (config.iosSquircleIcons) {
                    IosStyleUtils.applyIosIconShape(this, 0.235f)
                }
            }

            val label = TextView(context).apply {
                text = entry.label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            row.addView(icon)
            row.addView(label)
            alphaListContainer.addView(row)

            val divider = View(context).apply {
                setBackgroundColor(Color.argb(38, 255, 255, 255))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    IosStyleUtils.dp(context, 0.5f).coerceAtLeast(1)
                ).apply {
                    leftMargin = iconSize + IosStyleUtils.dp(context, 14f)
                }
            }
            alphaListContainer.addView(divider)
        }
    }

    private fun scrollToAlphabetSection(letter: Char) {
        val target = sectionHeaderViews[letter]
            ?: sectionHeaderViews.entries.firstOrNull { it.key >= letter }?.value
            ?: return
        alphaScrollView.scrollTo(0, target.top)
    }

    private fun showContextMenu(entry: AppEntry, anchor: View) {
        contextMenuLayer.removeAllViews()
        isContextMenuOpen = true
        contextMenuLayer.visibility = View.VISIBLE

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = IosStyleUtils.createContextMenuDrawable(context)
            setPadding(0, IosStyleUtils.dp(context, 8f), 0, IosStyleUtils.dp(context, 8f))
            elevation = IosStyleUtils.dpF(context, 16f)
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                IosStyleUtils.dp(context, 16f),
                IosStyleUtils.dp(context, 8f),
                IosStyleUtils.dp(context, 16f),
                IosStyleUtils.dp(context, 10f)
            )
        }
        val hdrIcon = ImageView(context).apply {
            setImageDrawable(entry.icon)
            scaleType = ImageView.ScaleType.CENTER_CROP
            layoutParams = LinearLayout.LayoutParams(
                IosStyleUtils.dp(context, 30f),
                IosStyleUtils.dp(context, 30f)
            ).apply { rightMargin = IosStyleUtils.dp(context, 10f) }
            IosStyleUtils.applyIosIconShape(this, 0.235f)
        }
        val hdrName = TextView(context).apply {
            text = entry.label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        header.addView(hdrIcon)
        header.addView(hdrName)
        card.addView(header)

        addMenuDivider(card)
        addMenuItem(card, "应用信息", Color.WHITE) {
            dismissContextMenu()
            openAppInfo(entry.packageName)
        }
        if (!entry.isSystemApp) {
            addMenuDivider(card)
            addMenuItem(card, "卸载 App", Color.parseColor("#FF453A")) {
                dismissContextMenu()
                uninstallApp(entry.packageName)
            }
        }
        addMenuDivider(card)
        addMenuItem(card, "刷新资源库", Color.argb(215, 255, 255, 255)) {
            dismissContextMenu()
            reloadAppsAsync()
        }

        val cardW = IosStyleUtils.dp(context, 236f)
        val lp = LayoutParams(cardW, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER
        }
        contextMenuLayer.addView(card, lp)

        card.scaleX = 0.78f
        card.scaleY = 0.78f
        card.alpha = 0f
        card.animate().alpha(1f).setDuration(150).start()
        IosStyleUtils.springScale(card, 1f, damping = 0.72f, stiffness = 480f)
    }

    private fun addMenuDivider(parent: LinearLayout) {
        val div = View(context).apply {
            setBackgroundColor(Color.argb(38, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(context, 0.5f).coerceAtLeast(1)
            )
        }
        parent.addView(div)
    }

    private fun addMenuItem(parent: LinearLayout, title: String, color: Int, onClick: () -> Unit) {
        val tv = TextView(context).apply {
            text = title
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setPadding(
                IosStyleUtils.dp(context, 18f),
                IosStyleUtils.dp(context, 13f),
                IosStyleUtils.dp(context, 18f),
                IosStyleUtils.dp(context, 13f)
            )
            setOnClickListener {
                IosStyleUtils.performTapHaptic(this)
                onClick()
            }
        }
        parent.addView(tv, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun dismissContextMenu() {
        if (!isContextMenuOpen) return
        isContextMenuOpen = false
        contextMenuLayer.removeAllViews()
        contextMenuLayer.visibility = View.GONE
    }

    private fun launchApp(entry: AppEntry) {
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = entry.componentName
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            context.startActivity(intent)
            onAppLaunched?.invoke()
        }
    }

    private fun openAppInfo(pkg: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", pkg, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    private fun uninstallApp(pkg: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$pkg")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }
}
