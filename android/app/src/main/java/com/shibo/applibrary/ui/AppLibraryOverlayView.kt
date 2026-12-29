package com.shibo.applibrary.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.ListView
import android.widget.BaseAdapter
import android.view.ViewGroup
import android.widget.TextView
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
    attachBackdrop: Boolean = true,
    private val onAppLaunched: (() -> Unit)? = null
) : FrameLayout(context) {

    private val searchMotion = GlassSpring(this, 0f, ::renderSearch)
    private val menuMotion = GlassSpring(this, 0f, ::renderMenu)
    private val pullDownSpring = GlassSpring(this, 0f, ::renderPullDown)
    private val bottomOverscrollSpring = GlassSpring(this, 0f, ::renderBottomOverscroll)
    private var bottomOverscrollPx = 0f
    private var bottomOverscrollActive = false
    private var bottomOverscrollStartRawX = 0f
    private var bottomOverscrollStartRawY = 0f
    private var pullDownVelocityTracker: VelocityTracker? = null
    private var overscrollVelocityTracker: VelocityTracker? = null
    private var disposed = false
    private var generation = 0
    private var gridWidth = 0
    private var pageProgress = 0f
    private var menuSurface: LiquidGlassFrameLayout? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var config = AppLibraryConfig.read(context)
    private var allApps: List<AppEntry> = emptyList()
    private var pods: List<AppCategoryPod> = emptyList()
    private val podViews = ArrayList<AppLibraryPodView>()

    // Background scrim & blurred wallpaper veil (placed behind Workspace when attached to DragLayer)
    private val pageBackdropLayer: FrameLayout
    private val scrimView: View
    private val backdropView = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private var backdropRequest = 0
    val pageBackdropView: View get() = pageBackdropLayer
    val hasPageBackdrop get() = backdropView.drawable != null

    // Layer 1: Main 2-column Liquid Glass pod grid scrolling underneath floating Liquid Glass search capsule
    private val gridLayer: FrameLayout
    private val topStatusScrimView: View
    private val searchCapsuleGlass: LiquidGlassFrameLayout
    private val capsuleGlowView: View
    private val capsuleInner: LinearLayout
    private val capsuleHint: TextView
    private val podScrollView: ScrollView
    private val podGridContainer: LinearLayout
    private val liveStripCapture = LiveGlassStripCapture(context)
    private var lastStripScrollY = Int.MIN_VALUE
    private var lastStripPodTransY = Float.NaN
    private var lastStripContainerTransY = Float.NaN
    private var lastStripCapTransY = Float.NaN
    private var lastStripWallpaper: Bitmap? = null
    private var stripDirty = true

    // Layer 2: Expanded category folder (4-column grid + large title, per-icon shared-element zoom)
    private val expandedLayer: FolderZoom
    private val expandedTitleView: TextView
    private val expandedGridContainer: LinearLayout
    private val expandedScrollView: ScrollView
    private var isExpandedOpen = false
    private var boundFolder: AppCategoryPod? = null
    private val expandedIcons = ArrayList<ImageView>()
    private val expandedLabels = ArrayList<TextView>()

    // Layer 3: Search + A-Z alphabetical list
    private val searchLayer: FrameLayout
    private val searchBackdropScrim: View
    private val activeSearchGlass: LiquidGlassFrameLayout
    private val searchEditText: EditText
    private val clearSearchBtn: ImageView
    private val cancelSearch: TextView
    private val alphabetIndex: IosAlphabetIndexView
    private val alphaScrollView: ListView
    private val searchResults = SearchResults()
    private val sectionPositions = LinkedHashMap<Char, Int>()
    private var isSearchMode = false
    private var appliedSearchBlurPx = -1f
    private var handoffStartBlurPx = 0f

    // Layer 4: Haptic Touch context menu
    private val contextMenuLayer: FrameLayout
    private var isContextMenuOpen = false

    // In-page top pull-down-to-search tracking (settled App Library grid mode only)
    private var pullDownShiftPx = 0f
    private var handoffStartShiftPx = 0f
    private var handoffStartScale = 1f
    private var handoffStartAlpha = 1f
    private var handoffStartCapsuleShiftPx = 0f
    private var handoffStartCapsuleInnerScale = 1f
    private var handoffStartCapsuleGlowAlpha = 0f
    private var pullDownArmed = false
    private var pullDownFromGrid = false
    private var pullDownActive = false
    private var pullDownDownRawX = 0f
    private var pullDownDownRawY = 0f
    private var pullDownCaptureRawY = 0f
    private var pullDownRawDistance = 0f
    private var pullDownCrossedThreshold = false
    private var searchSessionId = 0
    private var pendingShowIme: Runnable? = null

    private val pullDownThresholdPx: Float
        get() = IosStyleUtils.dpF(context, 44f)

    private val pullDownMaxShiftPx: Float
        get() = IosStyleUtils.dpF(context, 38f)

    private val bottomOverscrollMaxShiftPx: Float
        get() = IosStyleUtils.dpF(context, 52f)

    private val maxSearchBlurPx: Float
        get() = IosStyleUtils.dpF(context, 32f)

    private val maxPullDownPreviewBlurPx: Float
        get() = IosStyleUtils.dpF(context, 10f)

    private val headerRestBottomPx: Int
        get() = statusBarHeightPx + IosStyleUtils.dp(context, 82f)

    private val topEdgeGuardPx: Float
        get() {
            val sysTop = rootWindowInsets
                ?.getInsets(WindowInsets.Type.statusBars())
                ?.top ?: 0
            return maxOf(sysTop.toFloat(), statusBarHeightPx.toFloat()) + IosStyleUtils.dpF(context, 4f)
        }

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

        scrimView = View(context).apply {
            setBackgroundColor(Color.argb(config.scrimAlpha, 12, 14, 22))
            alpha = 0f
        }
        backdropView.alpha = 0f
        // The launcher can cross-fade a pre-blurred wallpaper without relayoutWindow per frame.
        pageBackdropLayer = FrameLayout(context).apply {
            isClickable = false
            isFocusable = false
            elevation = 0f
            translationZ = 0f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            visibility = if (attachBackdrop) View.VISIBLE else View.INVISIBLE
            addView(backdropView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(scrimView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        if (attachBackdrop) {
            addView(pageBackdropLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        // 1. Main Grid Layer (FrameLayout so podScrollView scrolls directly underneath the floating search pill!)
        gridLayer = object : FrameLayout(context) {
            override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
                // While armed at the top of podScrollView, prevent residual fling/EdgeEffect
                // from blocking gridLayer before gesture direction resolves.
                if (disallowIntercept && pullDownArmed && pullDownFromGrid && isPodScrollAtTop()) {
                    return
                }
                super.requestDisallowInterceptTouchEvent(disallowIntercept)
            }

            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                if (handleGridPullDownIntercept(ev)) return true
                return super.onInterceptTouchEvent(ev)
            }

            override fun onTouchEvent(ev: MotionEvent): Boolean {
                if (handleGridPullDownTouch(ev)) return true
                return super.onTouchEvent(ev)
            }
        }.apply {
            clipChildren = true
            clipToPadding = false
        }

        // Scrollable 2-Column Liquid Glass Category Pods (scrolls underneath floating search capsule)
        podGridContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(
                IosStyleUtils.dp(context, 18f),
                headerRestBottomPx,
                IosStyleUtils.dp(context, 18f),
                navBarHeightPx + IosStyleUtils.dp(context, 40f)
            )
        }

        podScrollView = object : ScrollView(context) {
            override fun getBottomFadingEdgeStrength(): Float = 0f

            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                if (pullDownActive) return false
                if (pullDownArmed && pullDownFromGrid &&
                    ev.actionMasked == MotionEvent.ACTION_MOVE &&
                    ev.rawY > pullDownDownRawY && isPodScrollAtTop()
                ) {
                    return false
                }
                if (handleBottomOverscrollIntercept(ev)) return true
                return super.onInterceptTouchEvent(ev)
            }

            override fun onTouchEvent(ev: MotionEvent): Boolean {
                if (pullDownActive) return false
                if (pullDownArmed && pullDownFromGrid &&
                    ev.actionMasked == MotionEvent.ACTION_MOVE &&
                    ev.rawY > pullDownDownRawY && isPodScrollAtTop()
                ) {
                    return true
                }
                if (handleBottomOverscrollTouch(ev)) return true
                return super.onTouchEvent(ev)
            }

            override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
                super.onScrollChanged(l, t, oldl, oldt)
                // Soft top status-bar frost veil appears progressively as pods pass behind the search pill.
                topStatusScrimView.alpha = LibraryMotion.scrollUnderTopVeilAlpha(
                    t, IosStyleUtils.dpF(context, 36f)
                )
                // Capture live scrolled content behind the floating search capsule + sync pod optics.
                refreshSearchCapsuleLiveBackdrop()
                invalidateVisiblePodGlass()
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipChildren = false
            clipToPadding = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(statusBarHeightPx + IosStyleUtils.dp(context, 28f))
            addView(
                podGridContainer,
                LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )
        }
        gridLayer.addView(
            podScrollView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        // Subtle progressive status-bar legibility veil above the floating search pill when scrolled
        topStatusScrimView = View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(66, 12, 14, 20),
                    Color.argb(24, 14, 16, 22),
                    Color.TRANSPARENT
                )
            )
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        gridLayer.addView(
            topStatusScrimView,
            LayoutParams(LayoutParams.MATCH_PARENT, statusBarHeightPx + IosStyleUtils.dp(context, 34f))
        )

        // Floating Kyant0 Liquid Glass Search Capsule (live scroll-behind convex lens refraction!)
        searchCapsuleGlass = LiquidGlassFrameLayout(
            context = context,
            cornerRadiusDp = 24f,
            glassStyle = LiquidGlassStyle.SEARCH_PILL
        ).apply {
            layoutParams = LayoutParams(
                LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(context, 48f)
            ).apply {
                topMargin = statusBarHeightPx + IosStyleUtils.dp(context, 18f)
                leftMargin = IosStyleUtils.dp(context, 18f)
                rightMargin = IosStyleUtils.dp(context, 18f)
            }
            elevation = IosStyleUtils.dpF(context, 4f)
            IosStyleUtils.attachPressBounce(this, 0.925f, inScrollContainer = false)
            setOnClickListener {
                IosStyleUtils.performTapHaptic(this)
                enterSearchMode(showKeyboard = true)
            }
        }

        capsuleInner = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        val capsuleIcon = ImageView(context).apply {
            setImageDrawable(IosStyleUtils.createSearchIconDrawable(context, Color.argb(235, 255, 255, 255)))
            layoutParams = LinearLayout.LayoutParams(
                IosStyleUtils.dp(context, 17f),
                IosStyleUtils.dp(context, 17f)
            ).apply {
                rightMargin = IosStyleUtils.dp(context, 7f)
            }
        }
        capsuleHint = TextView(context).apply {
            text = "正在读取应用…"
            setTextColor(Color.argb(246, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setShadowLayer(5.5f, 0f, 1.2f, Color.argb(128, 0, 0, 0))
        }
        capsuleInner.addView(capsuleIcon)
        capsuleInner.addView(capsuleHint)
        searchCapsuleGlass.setOnLongClickListener {
            capsuleHint.text = "正在刷新…"
            reloadAppsAsync()
            true
        }
        capsuleGlowView = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = IosStyleUtils.dpF(context, 24f)
                setColor(Color.argb(115, 255, 255, 255))
                setStroke(IosStyleUtils.dp(context, 1f).coerceAtLeast(1), Color.argb(190, 255, 255, 255))
            }
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        searchCapsuleGlass.addView(
            capsuleGlowView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )
        searchCapsuleGlass.addView(capsuleInner)
        gridLayer.addView(searchCapsuleGlass)
        addView(gridLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // 2. Expanded Category Folder Layer
        expandedLayer = FolderZoom(context, gridLayer).apply {
            visibility = View.INVISIBLE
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setShadowLayer(8f, 0f, 2f, Color.argb(115, 0, 0, 0))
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
            setOnClickListener { closeExpandedFolder() }
        }
        expandedScrollView = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            isFillViewport = true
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

        // 3. Search + A-Z Alphabetical List Layer (luminous frosted wallpaper veil + smooth capsule morph)
        searchLayer = FrameLayout(context).apply {
            isClickable = true
            visibility = View.GONE
            alpha = 0f
            clipChildren = false
            clipToPadding = false
        }

        searchBackdropScrim = View(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.argb(60, 12, 14, 22),
                    Color.argb(48, 14, 16, 24),
                    Color.argb(64, 10, 12, 20)
                )
            )
            alpha = 0f
            isClickable = false
            isFocusable = false
        }
        searchLayer.addView(searchBackdropScrim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        val searchRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(0, statusBarHeightPx + IosStyleUtils.dp(context, 18f), 0, 0)
        }

        val searchTopRow = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(context, 48f)
            ).apply {
                leftMargin = IosStyleUtils.dp(context, 18f)
                rightMargin = IosStyleUtils.dp(context, 18f)
                bottomMargin = IosStyleUtils.dp(context, 10f)
            }
        }

        val cancelSlotReservePx = IosStyleUtils.dp(context, 56f)
        activeSearchGlass = LiquidGlassFrameLayout(
            context = context,
            cornerRadiusDp = 24f,
            glassStyle = LiquidGlassStyle.ACTIVE_SEARCH
        ).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        val activeCapsuleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(IosStyleUtils.dp(context, 14f), 0, cancelSlotReservePx + IosStyleUtils.dp(context, 10f), 0)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        val activeSearchIcon = ImageView(context).apply {
            setImageDrawable(IosStyleUtils.createSearchIconDrawable(context, Color.argb(230, 255, 255, 255)))
            layoutParams = LinearLayout.LayoutParams(
                IosStyleUtils.dp(context, 16f),
                IosStyleUtils.dp(context, 16f)
            ).apply {
                rightMargin = IosStyleUtils.dp(context, 8f)
            }
        }

        searchEditText = EditText(context).apply {
            hint = "App 资源库"
            setHintTextColor(Color.argb(200, 255, 255, 255))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            setShadowLayer(4f, 0f, 1f, Color.argb(95, 0, 0, 0))
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val q = s?.toString().orEmpty()
                    clearSearchBtn.visibility = if (q.isEmpty()) View.GONE else View.VISIBLE
                    if (isSearchMode) rebuildAlphabetList(q)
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

        // Clean white borderless "取消" action matching iOS 27 reference video (00:16.500)
        cancelSearch = TextView(context).apply {
            text = "取消"
            contentDescription = "取消搜索"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setShadowLayer(5f, 0f, 1.2f, Color.argb(120, 0, 0, 0))
            setPadding(IosStyleUtils.dp(context, 10f), 0, IosStyleUtils.dp(context, 2f), 0)
            layoutParams = LayoutParams(
                LayoutParams.WRAP_CONTENT,
                LayoutParams.MATCH_PARENT
            ).apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
            }
            IosStyleUtils.attachPressBounce(this, 0.92f, inScrollContainer = false)
            setOnClickListener {
                IosStyleUtils.performTapHaptic(this)
                exitSearchMode()
            }
        }
        searchTopRow.addView(activeSearchGlass)
        searchTopRow.addView(cancelSearch)
        searchRoot.addView(searchTopRow)

        // List + right-side A-Z index bar container
        val listFrame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        alphaScrollView = ListView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            divider = null
            clipToPadding = false
            setPadding(IosStyleUtils.dp(context, 21f), IosStyleUtils.dp(context, 4f),
                IosStyleUtils.dp(context, 32f), navBarHeightPx + IosStyleUtils.dp(context, 40f))
            adapter = searchResults
            setSelector(android.graphics.drawable.ColorDrawable(Color.argb(32, 255, 255, 255)))
            setOnItemClickListener { _, _, position, _ ->
                searchResults.getItem(position)?.let { entry ->
                    IosStyleUtils.performTapHaptic(this)
                    hideKeyboard()
                    launchApp(entry)
                }
            }
            setOnItemLongClickListener { _, view, position, _ ->
                val entry = searchResults.getItem(position) ?: return@setOnItemLongClickListener false
                IosStyleUtils.performLongPressHaptic(view)
                hideKeyboard()
                showContextMenu(entry, (view as SearchRow).icon)
                true
            }
        }
        listFrame.addView(alphaScrollView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        alphabetIndex = IosAlphabetIndexView(context) { letter ->
            scrollToAlphabetSection(letter)
        }
        listFrame.addView(
            alphabetIndex,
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
            setBackgroundColor(Color.argb(84, 6, 8, 14))
            setOnClickListener { dismissContextMenu() }
        }
        addView(contextMenuLayer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun applyConfig(newConfig: AppLibraryConfig.Snapshot) {
        val iconStyleChanged = newConfig.iosSquircleIcons != config.iosSquircleIcons
        val scrimChanged = newConfig.scrimAlpha != config.scrimAlpha
        config = newConfig
        scrimView.setBackgroundColor(Color.argb(config.scrimAlpha, 12, 14, 22))
        if (iconStyleChanged && pods.isNotEmpty()) {
            rebuildPodGrid()
        } else if (scrimChanged) {
            stripDirty = true
            refreshSearchCapsuleLiveBackdrop(force = true)
        }
    }

    fun preparePageBackdrop(changed: Boolean = false) {
        if (disposed) return
        val request = ++backdropRequest
        val radius = config.blurRadius
        if (changed || radius == 0) backdropView.setImageDrawable(null)
        executor.execute {
            val bitmap = runCatching {
                LiquidGlassBackdropCache.preparePageBackdrop(context, radius, changed)
            }.getOrNull()
            mainHandler.post {
                if (disposed || request != backdropRequest) return@post
                if (bitmap != null) backdropView.setImageBitmap(bitmap)
                else backdropView.setImageDrawable(null)
                stripDirty = true
                invalidateAllLiquidGlass()
                refreshSearchCapsuleLiveBackdrop(force = true)
            }
        }
    }

    /** Content follows the finger 1:1. Only the wallpaper veil behind the desktop uses eased opacity. */
    fun updatePageProgress(progress: Float, screenWidth: Int) {
        val p = progress.coerceIn(0f, 1f)
        pageProgress = p
        if (p < 0.99f) {
            if (pullDownArmed || pullDownActive || pullDownShiftPx > 0f || pullDownSpring.running) {
                cancelPullDownImmediate()
            }
            if (bottomOverscrollActive || bottomOverscrollPx != 0f || bottomOverscrollSpring.running) {
                cancelBottomOverscrollImmediate()
            }
            if (isSearchMode) hideKeyboard()
        }
        val x = (1f - p) * screenWidth
        val veil = LibraryMotion.smooth(p)
        pageBackdropLayer.visibility = if (p > 0f) View.VISIBLE else View.INVISIBLE
        scrimView.alpha = veil
        backdropView.alpha = veil
        gridLayer.translationX = x
        expandedLayer.translationX = x
        searchLayer.translationX = x
        contextMenuLayer.translationX = x
        if (p > 0.05f && stripDirty) {
            refreshSearchCapsuleLiveBackdrop()
        }
        invalidateAllLiquidGlass()
    }

    private fun applyPodScrollBlur(radiusPx: Float) {
        val clamped = if (radiusPx >= 0.5f) radiusPx else 0f
        if (abs(clamped - appliedSearchBlurPx) < 0.45f && (clamped > 0f) == (appliedSearchBlurPx > 0f)) return
        appliedSearchBlurPx = clamped
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                podScrollView.setRenderEffect(
                    if (clamped >= 0.5f) {
                        RenderEffect.createBlurEffect(clamped, clamped, Shader.TileMode.CLAMP)
                    } else null
                )
            }
        }
    }

    private fun refreshSearchCapsuleLiveBackdrop(force: Boolean = false) {
        if (disposed || liveStripCapture.capturing) return
        if (searchCapsuleGlass.width <= 0 || searchCapsuleGlass.height <= 0 || width <= 0 || height <= 0) {
            stripDirty = true
            return
        }
        val curScrollY = podScrollView.scrollY
        val curPodTransY = podScrollView.translationY
        val curContainerTransY = podGridContainer.translationY
        val curCapTransY = searchCapsuleGlass.translationY
        val curWp = LiquidGlassBackdropCache.currentGlassLensBackdrop()
        val changed = force || stripDirty ||
            curScrollY != lastStripScrollY ||
            abs(curPodTransY - lastStripPodTransY) > 0.5f ||
            abs(curContainerTransY - lastStripContainerTransY) > 0.5f ||
            abs(curCapTransY - lastStripCapTransY) > 0.5f ||
            curWp !== lastStripWallpaper
        if (!changed) return

        lastStripScrollY = curScrollY
        lastStripPodTransY = curPodTransY
        lastStripContainerTransY = curContainerTransY
        lastStripCapTransY = curCapTransY
        lastStripWallpaper = curWp
        stripDirty = false

        liveStripCapture.captureBehindCapsule(
            targetCapsule = searchCapsuleGlass,
            scrollView = podScrollView,
            podGridContainer = podGridContainer,
            screenWidth = width,
            screenHeight = height,
            scrimColor = Color.argb(config.scrimAlpha, 12, 14, 22)
        )
    }

    private fun renderPullDown(shiftPx: Float) {
        // Keep raw shiftPx unclamped for spatial translation so ElasticRebound bounces past 0f naturally,
        // while strictly clamping visual opacity, blur, and glow outputs to non-negative pull distances.
        pullDownShiftPx = shiftPx
        if (isSearchMode || searchMotion.running) return
        val v = LibraryMotion.pullDownVisualsFromShift(
            shiftPx = shiftPx.coerceAtLeast(0f),
            thresholdPx = pullDownThresholdPx,
            maxShiftPx = pullDownMaxShiftPx
        )
        podScrollView.pivotX = (podScrollView.width * 0.5f).takeIf { it > 0f } ?: (width * 0.5f)
        podScrollView.pivotY = 0f
        podScrollView.translationY = shiftPx
        podScrollView.scaleX = v.podScale
        podScrollView.scaleY = v.podScale
        podScrollView.alpha = v.podAlpha
        applyPodScrollBlur(LibraryMotion.pullDownBlurRadiusPx(v.readiness, maxPullDownPreviewBlurPx))
        searchCapsuleGlass.translationY = shiftPx * 0.22f
        capsuleInner.scaleX = v.capsuleInnerScale
        capsuleInner.scaleY = v.capsuleInnerScale
        capsuleGlowView.alpha = v.capsuleGlowAlpha
        if (abs(shiftPx) > 0.01f) {
            refreshSearchCapsuleLiveBackdrop()
            invalidateVisiblePodGlass()
        }
    }

    private fun resetHandoffVisuals() {
        handoffStartShiftPx = 0f
        handoffStartScale = 1f
        handoffStartAlpha = 1f
        handoffStartBlurPx = 0f
        handoffStartCapsuleShiftPx = 0f
        handoffStartCapsuleInnerScale = 1f
        handoffStartCapsuleGlowAlpha = 0f
    }

    private fun renderBottomOverscroll(offsetPx: Float) {
        bottomOverscrollPx = offsetPx
        podGridContainer.translationY = offsetPx
        if (abs(offsetPx) > 0.01f) {
            refreshSearchCapsuleLiveBackdrop()
            invalidateVisiblePodGlass()
        }
    }

    private fun cancelBottomOverscrollImmediate() {
        bottomOverscrollActive = false
        overscrollVelocityTracker?.recycle()
        overscrollVelocityTracker = null
        bottomOverscrollSpring.snap(0f)
        bottomOverscrollPx = 0f
    }

    private fun isPodScrollAtBottom(): Boolean {
        val maxScrollY = (podGridContainer.height - podScrollView.height).coerceAtLeast(0)
        return podScrollView.scrollY >= maxScrollY - IosStyleUtils.dp(context, 1f)
    }

    private fun handleBottomOverscrollIntercept(ev: MotionEvent): Boolean {
        if (pageProgress < 0.99f || isInSubMode() || pullDownActive || searchMotion.running) {
            if (bottomOverscrollActive) cancelBottomOverscrollImmediate()
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (bottomOverscrollSpring.running) bottomOverscrollSpring.cancel()
                overscrollVelocityTracker?.recycle()
                overscrollVelocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                bottomOverscrollStartRawX = ev.rawX
                bottomOverscrollStartRawY = ev.rawY
            }
            MotionEvent.ACTION_MOVE -> {
                overscrollVelocityTracker?.addMovement(ev)
                val dx = ev.rawX - bottomOverscrollStartRawX
                val dy = ev.rawY - bottomOverscrollStartRawY
                if (!bottomOverscrollActive && isPodScrollAtBottom() &&
                    dy < -touchSlop && abs(dy) > abs(dx) * 1.25f
                ) {
                    bottomOverscrollActive = true
                    bottomOverscrollStartRawY = ev.rawY
                    bottomOverscrollSpring.cancel()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!bottomOverscrollActive) {
                    overscrollVelocityTracker?.recycle()
                    overscrollVelocityTracker = null
                }
            }
        }
        return false
    }

    private fun handleBottomOverscrollTouch(ev: MotionEvent): Boolean {
        if (pageProgress < 0.99f || isInSubMode() || pullDownActive || searchMotion.running) {
            if (bottomOverscrollActive) cancelBottomOverscrollImmediate()
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (bottomOverscrollSpring.running) {
                    bottomOverscrollSpring.cancel()
                }
                overscrollVelocityTracker?.recycle()
                overscrollVelocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                bottomOverscrollStartRawX = ev.rawX
                bottomOverscrollStartRawY = ev.rawY
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                overscrollVelocityTracker?.addMovement(ev)
                if (!bottomOverscrollActive) {
                    val dx = ev.rawX - bottomOverscrollStartRawX
                    val dy = ev.rawY - bottomOverscrollStartRawY
                    if (dy < -touchSlop && abs(dy) > abs(dx) * 1.25f && isPodScrollAtBottom()) {
                        bottomOverscrollActive = true
                        bottomOverscrollStartRawY = ev.rawY
                        bottomOverscrollSpring.cancel()
                    } else {
                        if (!isPodScrollAtBottom()) {
                            bottomOverscrollStartRawX = ev.rawX
                            bottomOverscrollStartRawY = ev.rawY
                        }
                        return false
                    }
                }
                val excessUp = (bottomOverscrollStartRawY - ev.rawY).coerceAtLeast(0f)
                if (excessUp <= 0f) {
                    bottomOverscrollActive = false
                    bottomOverscrollSpring.snap(0f)
                    return false
                }
                val damped = -LibraryMotion.overscrollDampedShift(excessUp, bottomOverscrollMaxShiftPx)
                bottomOverscrollSpring.snap(damped)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasActive = bottomOverscrollActive
                bottomOverscrollActive = false
                val releaseVel = overscrollVelocityTracker?.let { vt ->
                    vt.addMovement(ev)
                    vt.computeCurrentVelocity(1000)
                    vt.yVelocity * 0.35f
                } ?: 0f
                overscrollVelocityTracker?.recycle()
                overscrollVelocityTracker = null
                if (wasActive || abs(bottomOverscrollPx) > 0.5f) {
                    val vel = if (ev.actionMasked == MotionEvent.ACTION_CANCEL) 0f else releaseVel
                    bottomOverscrollSpring.release(
                        from = bottomOverscrollPx,
                        velocity = vel,
                        target = 0f,
                        spec = LibraryMotion.overscrollReturn,
                        pageEdgeClamp = false
                    )
                    return wasActive
                }
            }
        }
        return false
    }

    private fun renderSearch(value: Float) {
        // Keep raw spring value unclamped for spatial transforms (Mochi Present organic overshoot),
        // while strictly clamping alpha, blur, and clip/inset outputs.
        val rawT = value
        val t = value.coerceIn(0f, 1f)
        val openFade = LibraryMotion.smooth(t * 1.55f)
        gridLayer.alpha = 1f

        // Real-time blur-out / blur-in on podScrollView while the floating search pill stays razor-sharp.
        val baseShift = IosStyleUtils.dpF(context, 24f)
        podScrollView.pivotX = (podScrollView.width * 0.5f).takeIf { it > 0f } ?: (width * 0.5f)
        podScrollView.pivotY = 0f
        podScrollView.translationY = LibraryMotion.searchGridShift(rawT, handoffStartShiftPx, baseShift)
        val podScale = LibraryMotion.searchGridScale(rawT, handoffStartScale)
        podScrollView.scaleX = podScale
        podScrollView.scaleY = podScale
        val podAlpha = LibraryMotion.searchGridAlpha(t, handoffStartAlpha)
        podScrollView.alpha = podAlpha
        val blurPx = if (podAlpha <= 0.005f) 0f else LibraryMotion.searchBlurRadiusPx(t, handoffStartBlurPx, maxSearchBlurPx)
        applyPodScrollBlur(blurPx)

        val capsuleY = LibraryMotion.lerp(handoffStartCapsuleShiftPx, 0f, rawT)
        val capsuleSwap = LibraryMotion.smooth((t * 3.0f).coerceIn(0f, 1f))
        searchCapsuleGlass.translationY = capsuleY
        searchCapsuleGlass.alpha = 1f - capsuleSwap
        val innerScale = LibraryMotion.lerp(handoffStartCapsuleInnerScale, 1f, rawT).coerceAtLeast(0.5f)
        capsuleInner.scaleX = innerScale
        capsuleInner.scaleY = innerScale
        capsuleGlowView.alpha = LibraryMotion.lerp(handoffStartCapsuleGlowAlpha, 0f, t).coerceIn(0f, 1f)
        topStatusScrimView.alpha = LibraryMotion.scrollUnderTopVeilAlpha(
            podScrollView.scrollY, IosStyleUtils.dpF(context, 36f)
        ) * (1f - capsuleSwap)

        // Layout-free search pill width morph (inset right edge inside RenderNode bounds) + borderless white "取消".
        searchLayer.alpha = if (t > 0.001f) 1f else 0f
        searchBackdropScrim.alpha = openFade
        val cancelSlotPx = (cancelSearch.width + IosStyleUtils.dp(context, 8f))
            .takeIf { cancelSearch.width > 0 }?.toFloat()
            ?: IosStyleUtils.dpF(context, 56f)
        activeSearchGlass.translationY = capsuleY
        activeSearchGlass.alpha = capsuleSwap
        activeSearchGlass.visualInsetRightPx = LibraryMotion.searchCapsuleInsetRightPx(t, cancelSlotPx)
        val activeSpan = (activeSearchGlass.width - cancelSlotPx).takeIf { activeSearchGlass.width > 0 }
            ?: (width - IosStyleUtils.dp(context, 92f)).coerceAtLeast(1).toFloat()
        activeSearchGlass.getChildAt(0)?.translationX = (activeSpan * 0.24f) * (1f - rawT)

        cancelSearch.translationY = capsuleY
        cancelSearch.alpha = LibraryMotion.searchCancelAlpha(t)
        cancelSearch.translationX = LibraryMotion.searchCancelSlidePx(rawT, IosStyleUtils.dpF(context, 22f))

        alphaScrollView.alpha = LibraryMotion.smooth(((t - 0.14f) / 0.86f).coerceIn(0f, 1f))
        alphabetIndex.alpha = alphaScrollView.alpha
        alphaScrollView.pivotX = (alphaScrollView.width * 0.5f).takeIf { it > 0f } ?: (width * 0.5f)
        alphaScrollView.pivotY = 0f
        val listScale = LibraryMotion.lerp(0.965f, 1f, rawT).coerceAtLeast(0.5f)
        alphaScrollView.scaleX = listScale
        alphaScrollView.scaleY = listScale
        alphaScrollView.translationY = IosStyleUtils.dpF(context, 28f) * (1f - rawT)
        activeSearchGlass.invalidate()
    }

    private fun renderMenu(value: Float) {
        val t = value.coerceIn(0f, 1f)
        contextMenuLayer.alpha = LibraryMotion.smooth(t * 1.52f)
        menuSurface?.apply {
            scaleX = .57f + .43f * value
            scaleY = .48f + .52f * value
            getChildAt(0)?.alpha = LibraryMotion.smooth((t - .12f) / .75f)
            invalidate()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Never claim a fresh launcher stream on the exposed side of a closing page.
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ev.x < gridLayer.translationX) return false
        if (ev.actionMasked == MotionEvent.ACTION_DOWN &&
            ((searchMotion.running && !isSearchMode) ||
             (menuMotion.running && !isContextMenuOpen))) return true
        return super.dispatchTouchEvent(ev)
    }

    fun dispose() {
        disposed = true
        generation++
        searchSessionId++
        cancelPendingShowIme()
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        applyPodScrollBlur(0f)
        liveStripCapture.release()
        searchCapsuleGlass.clearLiveStripBackdrop()
        pageBackdropLayer.visibility = View.INVISIBLE
        backdropView.setImageDrawable(null)
        expandedLayer.reset()
        pullDownVelocityTracker?.recycle()
        pullDownVelocityTracker = null
        overscrollVelocityTracker?.recycle()
        overscrollVelocityTracker = null
        pullDownSpring.cancel()
        bottomOverscrollSpring.cancel()
        searchMotion.cancel()
        menuMotion.cancel()
    }

    private fun invalidateVisiblePodGlass() {
        val scrollTop = podScrollView.scrollY
        val scrollBottom = scrollTop + podScrollView.height
        val containerTop = podGridContainer.top
        for (pv in podViews) {
            val row = pv.parent as? View ?: continue
            if (containerTop + row.bottom >= scrollTop && containerTop + row.top <= scrollBottom) {
                pv.invalidateGlass()
            }
        }
    }

    fun invalidateAllLiquidGlass() {
        searchCapsuleGlass.invalidate()
        if (isSearchMode) { activeSearchGlass.invalidate() }
        menuSurface?.invalidate()
        invalidateVisiblePodGlass()
    }

    fun reloadAppsAsync(retry: Boolean = true) {
        if (disposed) return
        val request = ++generation
        executor.execute {
            // Warm up Liquid Glass blurred wallpaper cache on background thread
            runCatching { LiquidGlassBackdropCache.getWallpaperBitmap(context) }
            val loaded = runCatching { AppCategoryEngine.loadAllApps(context) }
                .onFailure { android.util.Log.e("AppleAppLibrary", "loadAllApps failed", it) }
                .getOrDefault(emptyList())
            val builtPods = AppCategoryEngine.buildCategoryPods(loaded)
            android.util.Log.i("AppleAppLibrary", "Loaded ${loaded.size} apps into ${builtPods.size} pods")
            mainHandler.post {
                if (disposed || generation != request) return@post
                if (retry && loaded.size < 10) {
                    mainHandler.postDelayed({
                        if (!disposed && generation == request) reloadAppsAsync(retry = false)
                    }, 2200L)
                }
                if (loaded.isEmpty()) {
                    capsuleHint.text = if (retry) "正在重新读取…" else "未读到应用，长按重试"
                    return@post
                }
                val count = loaded.map { it.packageName }.distinct().size
                capsuleHint.text = "App 资源库"
                searchCapsuleGlass.contentDescription = "共 $count 个应用，点击搜索，长按刷新"
                allApps = loaded
                pods = builtPods
                invalidateAllLiquidGlass()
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
        searchSessionId++
        cancelPendingShowIme()
        if (isSearchMode) hideKeyboard()
        isContextMenuOpen = false
        isExpandedOpen = false
        isSearchMode = false
        resetHandoffVisuals()
        cancelPullDownImmediate()
        cancelBottomOverscrollImmediate()
        gridLayer.translationY = 0f
        gridLayer.scaleX = 1f
        gridLayer.scaleY = 1f
        gridLayer.alpha = 1f
        applyPodScrollBlur(0f)
        podScrollView.alpha = 1f
        podScrollView.scaleX = 1f
        podScrollView.scaleY = 1f
        podScrollView.translationY = 0f
        searchCapsuleGlass.alpha = 1f
        searchCapsuleGlass.translationY = 0f
        topStatusScrimView.alpha = 0f
        activeSearchGlass.visualInsetRightPx = 0f
        if (expandedLayer.visibility == View.VISIBLE || expandedLayer.running) expandedLayer.reset()
        if (searchLayer.visibility != View.VISIBLE && contextMenuLayer.visibility != View.VISIBLE &&
            !searchMotion.running && !menuMotion.running) {
            podScrollView.scrollTo(0, 0)
            stripDirty = true
            return
        }
        searchMotion.snap(0f)
        menuMotion.snap(0f)
        contextMenuLayer.removeAllViews()
        menuSurface = null
        contextMenuLayer.visibility = View.GONE
        searchLayer.visibility = View.GONE
        searchEditText.clearFocus()
        searchEditText.text?.clear()
        gridLayer.visibility = View.VISIBLE
        gridLayer.alpha = 1f
        gridLayer.scaleX = 1f
        gridLayer.scaleY = 1f
        gridLayer.translationY = 0f
        applyPodScrollBlur(0f)
        podScrollView.alpha = 1f
        searchCapsuleGlass.alpha = 1f
        topStatusScrimView.alpha = 0f
        activeSearchGlass.visualInsetRightPx = 0f
        resetHandoffVisuals()
        cancelPullDownImmediate()
        cancelBottomOverscrollImmediate()
        podScrollView.scrollTo(0, 0)
        stripDirty = true
    }

    private fun isPodScrollAtTop(): Boolean =
        podScrollView.scrollY <= IosStyleUtils.dp(context, 2f)

    private fun isInHeaderZone(gridLocalY: Float): Boolean {
        val capBottom = searchCapsuleGlass.bottom
        val headerBottom = if (capBottom > 0) {
            capBottom + IosStyleUtils.dpF(context, 12f)
        } else {
            headerRestBottomPx.toFloat()
        }
        return gridLocalY < headerBottom
    }

    private fun armPullDownIfEligible(ev: MotionEvent) {
        pullDownArmed = false
        pullDownFromGrid = false
        pullDownActive = false
        pullDownRawDistance = 0f
        pullDownCrossedThreshold = false

        val inHeader = isInHeaderZone(ev.y)
        val atTop = !inHeader && isPodScrollAtTop()
        val inTransition = expandedLayer.running || searchMotion.running || menuMotion.running
        val eligible = LibraryMotion.canArmPullDownToSearch(
            pageProgress = pageProgress,
            inSubMode = isInSubMode(),
            inTransition = inTransition,
            downY = ev.y,
            viewportHeight = gridLayer.height.takeIf { it > 0 } ?: height,
            topGuardPx = topEdgeGuardPx,
            inHeaderZone = inHeader,
            atScrollTop = atTop
        )
        if (eligible) {
            pullDownArmed = true
            pullDownFromGrid = atTop
            pullDownDownRawX = ev.rawX
            pullDownDownRawY = ev.rawY
        }
    }

    private fun tryActivatePullDown(ev: MotionEvent): Boolean {
        if (!pullDownArmed || pullDownActive) return pullDownActive
        if (isInSubMode() || pageProgress < 0.99f ||
            expandedLayer.running || searchMotion.running || menuMotion.running
        ) {
            pullDownArmed = false
            pullDownFromGrid = false
            return false
        }
        val dx = ev.rawX - pullDownDownRawX
        val dy = ev.rawY - pullDownDownRawY
        if (LibraryMotion.cancelsPullDownArm(dx, dy, touchSlop)) {
            pullDownArmed = false
            pullDownFromGrid = false
            return false
        }
        if (LibraryMotion.isPullDownIntent(dx, dy, touchSlop)) {
            pullDownActive = true
            pullDownArmed = false
            pullDownSpring.cancel()
            pullDownVelocityTracker?.recycle()
            pullDownVelocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
            pullDownCaptureRawY = pullDownDownRawY + touchSlop
            pullDownRawDistance = 0f
            pullDownCrossedThreshold = false
            updatePullDownDrag(ev.rawY)
            return true
        }
        return false
    }

    private fun updatePullDownDrag(rawY: Float) {
        val rawDown = (rawY - pullDownCaptureRawY).coerceAtLeast(0f)
        pullDownRawDistance = rawDown
        val crossed = rawDown >= pullDownThresholdPx
        if (crossed && !pullDownCrossedThreshold) {
            pullDownCrossedThreshold = true
            IosStyleUtils.performIndexTickHaptic(this)
        } else if (!crossed && pullDownCrossedThreshold) {
            pullDownCrossedThreshold = false
        }
        val shift = LibraryMotion.pullDownDampedShift(rawDown, pullDownMaxShiftPx)
        pullDownSpring.snap(shift)
    }

    private fun finishPullDown(cancelled: Boolean) {
        val rawDown = pullDownRawDistance
        val wasActive = pullDownActive
        val releaseVelPxPerSec = pullDownVelocityTracker?.let { vt ->
            vt.computeCurrentVelocity(1000)
            vt.yVelocity * 0.45f
        } ?: 0f
        pullDownVelocityTracker?.recycle()
        pullDownVelocityTracker = null
        pullDownArmed = false
        pullDownFromGrid = false
        pullDownActive = false
        pullDownRawDistance = 0f
        pullDownCrossedThreshold = false
        if (!wasActive) return

        val shouldTrigger = LibraryMotion.shouldTriggerPullDownSearch(
            rawDownPx = rawDown,
            thresholdPx = pullDownThresholdPx,
            cancelled = cancelled
        )
        if (shouldTrigger && pageProgress >= 0.99f && !isInSubMode()) {
            val visuals = LibraryMotion.pullDownVisualsFromShift(
                shiftPx = pullDownShiftPx,
                thresholdPx = pullDownThresholdPx,
                maxShiftPx = pullDownMaxShiftPx
            )
            pullDownSpring.snap(0f, draw = false)
            pullDownShiftPx = 0f
            IosStyleUtils.performTapHaptic(this)
            enterSearchMode(showKeyboard = true, handoff = visuals)
        } else {
            val vel = if (cancelled) 0f else releaseVelPxPerSec
            pullDownSpring.release(
                from = pullDownShiftPx,
                velocity = vel,
                target = 0f,
                spec = LibraryMotion.pullDownReturn,
                pageEdgeClamp = false
            )
        }
    }

    private fun cancelPullDownImmediate() {
        pullDownVelocityTracker?.recycle()
        pullDownVelocityTracker = null
        pullDownArmed = false
        pullDownFromGrid = false
        pullDownActive = false
        pullDownRawDistance = 0f
        pullDownCrossedThreshold = false
        pullDownSpring.snap(0f)
        applyPodScrollBlur(0f)
    }

    private fun handleGridPullDownIntercept(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                armPullDownIfEligible(ev)
                return false
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pullDownActive) {
                    finishPullDown(cancelled = true)
                } else {
                    pullDownArmed = false
                    pullDownFromGrid = false
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                return tryActivatePullDown(ev)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (pullDownActive) {
                    finishPullDown(cancelled = true)
                } else {
                    pullDownArmed = false
                    pullDownFromGrid = false
                }
                return false
            }
        }
        return false
    }

    private fun handleGridPullDownTouch(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                return pullDownArmed
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (pullDownActive) {
                    finishPullDown(cancelled = true)
                    return true
                }
                pullDownArmed = false
                pullDownFromGrid = false
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (pullDownActive) {
                    pullDownVelocityTracker?.addMovement(ev)
                    updatePullDownDrag(ev.rawY)
                    return true
                }
                if (pullDownArmed) {
                    tryActivatePullDown(ev)
                    return true
                }
                return false
            }
            MotionEvent.ACTION_UP -> {
                if (pullDownActive) {
                    pullDownVelocityTracker?.addMovement(ev)
                    updatePullDownDrag(ev.rawY)
                    finishPullDown(cancelled = false)
                    return true
                }
                pullDownArmed = false
                pullDownFromGrid = false
                return false
            }
            MotionEvent.ACTION_CANCEL -> {
                if (pullDownActive) {
                    finishPullDown(cancelled = true)
                    return true
                }
                pullDownArmed = false
                pullDownFromGrid = false
                return false
            }
        }
        return false
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        stripDirty = true
        if (w > 0 && w != gridWidth && pods.isNotEmpty()) {
            post { if (!disposed && width != gridWidth) rebuildPodGrid() }
        }
    }

    private fun rebuildPodGrid() {
        boundFolder = null
        if (!isExpandedOpen && !expandedLayer.running) {
            expandedIcons.clear()
            expandedLabels.clear()
            expandedGridContainer.removeAllViews()
        }
        podGridContainer.removeAllViews()
        podViews.clear()
        gridWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val sidePad = minOf((gridWidth * .066f).toInt(), IosStyleUtils.dp(context, 29f))
        val colGap = minOf((gridWidth * .046f).toInt(), IosStyleUtils.dp(context, 20f))
        val rowGap = IosStyleUtils.dp(context, 16f)
        val podSize = ((gridWidth - sidePad * 2 - colGap) / 2).coerceAtLeast(1)
        podGridContainer.setPadding(sidePad, headerRestBottomPx, sidePad,
            navBarHeightPx + IosStyleUtils.dp(context, 36f))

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
        stripDirty = true
        podGridContainer.post {
            if (!disposed) refreshSearchCapsuleLiveBackdrop(force = true)
        }
    }

    private fun openExpandedFolder(pod: AppCategoryPod, anchorPodView: AppLibraryPodView) {
        if (!anchorPodView.isAttachedToWindow || isInSubMode() || searchMotion.running) return
        cancelPullDownImmediate()
        if (boundFolder === pod && expandedLayer.isClosingFrom(anchorPodView)) {
            isExpandedOpen = true
            expandedLayer.reopen()
            return
        }
        if (expandedLayer.running) {
            expandedLayer.reset()
        }
        isExpandedOpen = true
        expandedScrollView.scrollTo(0, 0)
        // Keep only the most recent folder. Removing every row during the final
        // closing frame would force a layout pass through the host launcher.
        if (boundFolder !== pod) {
            bindFolder(pod)
            boundFolder = pod
        }
        expandedLayer.open(anchorPodView, expandedTitleView, expandedScrollView, expandedIcons, expandedLabels)
    }

    private fun bindFolder(pod: AppCategoryPod) {
        expandedTitleView.text = pod.title
        expandedGridContainer.removeAllViews()
        expandedIcons.clear()
        expandedLabels.clear()
        val cols = 4
        val screenW = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val contentW = screenW - IosStyleUtils.dp(context, 44f)
        val cellW = contentW / cols
        val iconSize = minOf(IosStyleUtils.dp(context, 58f), cellW - IosStyleUtils.dp(context, 10f)).coerceAtLeast(1)

        var idx = 0
        while (idx < pod.apps.size) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = IosStyleUtils.dp(context, 20f)
                }
            }
            for (c in 0 until cols) {
                val cell = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    clipChildren = false
                    clipToPadding = false
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                if (idx < pod.apps.size) {
                    val entry = pod.apps[idx]
                    val iconView = ImageView(context).apply {
                        setImageDrawable(entry.icon.constantState?.newDrawable(resources)?.mutate() ?: entry.icon)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = entry.label
                        layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
                        if (config.iosSquircleIcons) {
                            IosStyleUtils.applyIosIconShape(this, LibraryMotion.iosIconCornerRatio)
                        }
                        IosStyleUtils.attachPressBounce(this, 0.925f, inScrollContainer = true)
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
                    expandedIcons.add(iconView)
                    expandedLabels.add(labelView)
                    cell.addView(iconView)
                    cell.addView(labelView)
                }
                row.addView(cell)
                idx++
            }
            expandedGridContainer.addView(row)
        }
    }

    private fun closeExpandedFolder() {
        if (!isExpandedOpen) return
        isExpandedOpen = false
        expandedLayer.close()
    }

    private fun enterSearchMode(
        showKeyboard: Boolean,
        handoff: LibraryMotion.PullDownVisuals? = null
    ) {
        if (isInSubMode()) return
        if (expandedLayer.running) expandedLayer.reset()
        isSearchMode = true
        val session = ++searchSessionId
        cancelPendingShowIme()
        if (handoff != null) {
            handoffStartShiftPx = handoff.podShiftPx
            handoffStartScale = handoff.podScale
            handoffStartAlpha = handoff.podAlpha
            handoffStartBlurPx = LibraryMotion.pullDownBlurRadiusPx(handoff.readiness, maxPullDownPreviewBlurPx)
            handoffStartCapsuleShiftPx = handoff.capsuleShiftPx
            handoffStartCapsuleInnerScale = handoff.capsuleInnerScale
            handoffStartCapsuleGlowAlpha = handoff.capsuleGlowAlpha
        } else {
            resetHandoffVisuals()
        }
        if (searchEditText.text.isNullOrEmpty()) rebuildAlphabetList("") else searchEditText.setText("")
        searchLayer.visibility = View.VISIBLE
        searchMotion.snap(0f)
        searchMotion.animate(1f, LibraryMotion.searchOpen)
        if (showKeyboard) {
            requestSearchFocusAndKeyboard(session, attempt = 0)
        }
    }

    private fun requestSearchFocusAndKeyboard(session: Int, attempt: Int) {
        if (!isSearchMode || disposed || session != searchSessionId) return
        searchEditText.isFocusable = true
        searchEditText.isFocusableInTouchMode = true
        searchEditText.requestFocus()
        val showAction = Runnable {
            if (!isSearchMode || disposed || session != searchSessionId || !isAttachedToWindow) return@Runnable
            if (!searchEditText.isFocused) searchEditText.requestFocus()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val shown = imm?.showSoftInput(searchEditText, InputMethodManager.SHOW_IMPLICIT) == true
            searchEditText.windowInsetsController?.show(WindowInsets.Type.ime())
            val imeVisible = rootWindowInsets?.isVisible(WindowInsets.Type.ime()) == true
            if ((!shown || !imeVisible) && attempt < 2) {
                val retry = Runnable { requestSearchFocusAndKeyboard(session, attempt + 1) }
                pendingShowIme = retry
                mainHandler.postDelayed(retry, if (attempt == 0) 60L else 140L)
            }
        }
        pendingShowIme = showAction
        if (attempt == 0) {
            searchEditText.post(showAction)
        } else {
            showAction.run()
        }
    }

    private fun cancelPendingShowIme() {
        pendingShowIme?.let {
            searchEditText.removeCallbacks(it)
            mainHandler.removeCallbacks(it)
        }
        pendingShowIme = null
    }

    private fun exitSearchMode() {
        if (!isSearchMode) return
        isSearchMode = false
        searchSessionId++
        cancelPendingShowIme()
        hideKeyboard()
        searchEditText.clearFocus()
        resetHandoffVisuals()
        pullDownSpring.snap(0f, draw = false)
        pullDownShiftPx = 0f
        searchMotion.animate(0f, LibraryMotion.searchClose) {
            searchLayer.visibility = View.GONE
            searchEditText.text?.clear()
            gridLayer.alpha = 1f
            gridLayer.scaleX = 1f
            gridLayer.scaleY = 1f
            gridLayer.translationY = 0f
            applyPodScrollBlur(0f)
            podScrollView.alpha = 1f
            podScrollView.scaleX = 1f
            podScrollView.scaleY = 1f
            podScrollView.translationY = 0f
            searchCapsuleGlass.alpha = 1f
            searchCapsuleGlass.translationY = 0f
            topStatusScrimView.alpha = LibraryMotion.scrollUnderTopVeilAlpha(
                podScrollView.scrollY, IosStyleUtils.dpF(context, 36f)
            )
            activeSearchGlass.visualInsetRightPx = 0f
            resetHandoffVisuals()
            cancelPullDownImmediate()
            refreshSearchCapsuleLiveBackdrop(force = true)
        }
    }

    // Only build visible rows. Filtering never recreates the entire launcher icon hierarchy.
    private inner class SearchRow : LinearLayout(this@AppLibraryOverlayView.context) {
        val header = TextView(context)
        val icon = ImageView(context)
        val name = TextView(context)

        init {
            orientation = VERTICAL
            val inset = IosStyleUtils.dp(context, 56f)
            header.apply {
                setTextColor(Color.argb(205, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                setShadowLayer(4f, 0f, 1f, Color.argb(100, 0, 0, 0))
                gravity = Gravity.BOTTOM
                setPadding(0, IosStyleUtils.dp(context, 8f), 0, IosStyleUtils.dp(context, 4f))
            }
            addView(header, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            val line = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val side = IosStyleUtils.dp(context, 42f)
            icon.scaleType = ImageView.ScaleType.CENTER_CROP
            line.addView(icon, LinearLayout.LayoutParams(side, side).apply { rightMargin = inset - side })
            name.apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                setShadowLayer(4f, 0f, 1f, Color.argb(105, 0, 0, 0))
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            line.addView(name, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            addView(line, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, IosStyleUtils.dp(context, 56f)))
            addView(View(context).apply { setBackgroundColor(0x2EFFFFFF) },
                LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 1).apply { leftMargin = inset })
        }

        fun bind(entry: AppEntry, showHeader: Boolean) {
            header.text = entry.sectionLetter.toString()
            header.visibility = if (showHeader) View.VISIBLE else View.GONE
            name.text = entry.label
            icon.setImageDrawable(entry.icon.constantState?.newDrawable(resources)?.mutate() ?: entry.icon)
            if (config.iosSquircleIcons && !icon.clipToOutline) IosStyleUtils.applyIosIconShape(icon, .235f)
            else if (!config.iosSquircleIcons) icon.clipToOutline = false
        }
    }

    private inner class SearchResults : BaseAdapter() {
        var entries: List<AppEntry> = emptyList()
        override fun getCount() = entries.size.coerceAtLeast(1)
        override fun getItem(position: Int) = entries.getOrNull(position)
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (entries.isEmpty()) 1 else 0
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = entries.isNotEmpty()
        override fun getView(position: Int, recycled: View?, parent: ViewGroup): View {
            val entry = getItem(position) ?: return (recycled as? TextView ?: TextView(context).apply {
                text = "无匹配结果"
                setTextColor(0xCCFFFFFF.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER
                setPadding(0, IosStyleUtils.dp(context, 60f), 0, 0)
            })
            return (recycled as? SearchRow ?: SearchRow()).apply {
                bind(entry, sectionPositions[entry.sectionLetter] == position)
            }
        }
    }

    private fun rebuildAlphabetList(query: String) {
        sectionPositions.clear()
        val indexed = query.isBlank()
        alphabetIndex.visibility = if (indexed) VISIBLE else GONE
        searchResults.entries = if (indexed) allApps else allApps.filter { it.matchesQuery(query) }
        if (indexed) allApps.forEachIndexed { i, entry ->
            sectionPositions.putIfAbsent(entry.sectionLetter, i)
        }
        searchResults.notifyDataSetChanged()
        alphaScrollView.setSelection(0)
    }

    private fun scrollToAlphabetSection(letter: Char) {
        val index = sectionPositions[letter]
            ?: sectionPositions.entries.firstOrNull { it.key >= letter }?.value
            ?: return
        alphaScrollView.setSelection(index)
    }

    private fun showContextMenu(entry: AppEntry, anchor: View) {
        cancelPullDownImmediate()
        contextMenuLayer.removeAllViews()
        isContextMenuOpen = true
        contextMenuLayer.visibility = View.VISIBLE

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, IosStyleUtils.dp(context, 8f), 0, IosStyleUtils.dp(context, 8f))
            isClickable = true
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
            setImageDrawable(entry.icon.constantState?.newDrawable(resources)?.mutate() ?: entry.icon)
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

        val margin = IosStyleUtils.dp(context, 14f)
        val cardW = minOf(IosStyleUtils.dp(context, 250f), width - margin * 2).coerceAtLeast(1)
        val me = IntArray(2)
        val origin = IntArray(2)
        getLocationOnScreen(me)
        anchor.getLocationOnScreen(origin)
        val cx = origin[0] - me[0] + anchor.width / 2
        val top = origin[1] - me[1]
        val bottom = top + anchor.height
        val surface = LiquidGlassFrameLayout(
            context = context,
            cornerRadiusDp = 22f,
            glassStyle = LiquidGlassStyle.CONTEXT_MENU
        ).apply {
            addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            IosStyleUtils.applyFixedCornerRadius(this, 22f)
        }
        menuSurface = surface
        surface.measure(MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.AT_MOST))
        val h = surface.measuredHeight
        val fitsBelow = bottom + margin + h <= height - navBarHeightPx
        val minY = statusBarHeightPx + margin
        val y = if (fitsBelow) bottom + margin else top - h - margin
        val lp = LayoutParams(cardW, LayoutParams.WRAP_CONTENT).apply {
            leftMargin = (cx - cardW / 2).coerceIn(margin, maxOf(margin, width - margin - cardW))
            topMargin = y.coerceIn(minY, maxOf(minY, height - navBarHeightPx - h - margin))
        }
        surface.pivotX = (cx - lp.leftMargin).toFloat().coerceIn(0f, cardW.toFloat())
        surface.pivotY = if (fitsBelow) 0f else h.toFloat()
        contextMenuLayer.addView(surface, lp)
        menuMotion.snap(0f)
        menuMotion.animate(1f, LibraryMotion.menuOpen)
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
            setShadowLayer(3.5f, 0f, 1f, Color.argb(95, 0, 0, 0))
            setPadding(
                IosStyleUtils.dp(context, 18f),
                IosStyleUtils.dp(context, 13f),
                IosStyleUtils.dp(context, 18f),
                IosStyleUtils.dp(context, 13f)
            )
            IosStyleUtils.attachPressBounce(this, 0.965f, inScrollContainer = false)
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
        menuMotion.animate(0f, LibraryMotion.menuClose) {
            contextMenuLayer.removeAllViews()
            menuSurface = null
            contextMenuLayer.visibility = View.GONE
        }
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
        cancelPendingShowIme()
        searchEditText.windowInsetsController?.hide(WindowInsets.Type.ime())
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val token = searchEditText.windowToken ?: windowToken
        if (token != null) {
            imm?.hideSoftInputFromWindow(token, 0)
        }
    }
}
