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
import io.github.neoruaa.glasmio.scaffold.HeaderSprings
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
    private val onAppLaunched: (() -> Unit)? = null
) : FrameLayout(context) {

    private val searchMotion = GlassSpring(this, 0f, ::renderSearch)
    private val menuMotion = GlassSpring(this, 0f, ::renderMenu)
    private var disposed = false
    private var generation = 0
    private var gridWidth = 0
    private var menuSurface: LiquidGlassFrameLayout? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var config = AppLibraryConfig.read(context)
    private var allApps: List<AppEntry> = emptyList()
    private var pods: List<AppCategoryPod> = emptyList()
    private val podViews = ArrayList<AppLibraryPodView>()

    // Background scrim
    private val scrimView: View
    private val backdropView = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private var backdropRequest = 0
    val hasPageBackdrop get() = backdropView.drawable != null

    // Layer 1: Main 2-column Liquid Glass pod grid + full-pill Liquid Glass search capsule
    private val gridLayer: LinearLayout
    private val searchCapsuleGlass: LiquidGlassFrameLayout
    private val capsuleHint: TextView
    private val podScrollView: ScrollView
    private val podGridContainer: LinearLayout

    // Layer 2: Expanded category folder (4-column grid + large title, linear zoom from the selected pod)
    private val expandedLayer: FolderZoom
    private val expandedTitleView: TextView
    private val expandedGridContainer: LinearLayout
    private val expandedScrollView: ScrollView
    private var isExpandedOpen = false
    private var boundFolder: AppCategoryPod? = null
    private val expandedIcons = ArrayList<ImageView>()

    // Layer 3: Search + A-Z alphabetical list
    private val searchLayer: FrameLayout
    private val activeSearchGlass: LiquidGlassFrameLayout
    private val searchEditText: EditText
    private val clearSearchBtn: ImageView
    private val cancelSearch: LiquidGlassFrameLayout
    private val alphabetIndex: IosAlphabetIndexView
    private val alphaScrollView: ListView
    private val searchResults = SearchResults()
    private val sectionPositions = LinkedHashMap<Char, Int>()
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

        // The launcher can cross-fade a pre-blurred wallpaper without relayoutWindow per frame.
        addView(backdropView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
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
            refractionHeightDp = 12f,
            refractionAmountDp = 17f,
            chromaticAberration = .16f,
            tintAlpha = 0.21f
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(context, 48f)
            ).apply {
                leftMargin = IosStyleUtils.dp(context, 18f)
                rightMargin = IosStyleUtils.dp(context, 18f)
                bottomMargin = IosStyleUtils.dp(context, 14f)
            }
            IosStyleUtils.attachPressBounce(this, 0.978f)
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
        capsuleHint = TextView(context).apply {
            text = "正在读取应用…"
            setTextColor(Color.argb(230, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setShadowLayer(4f, 0f, 1f, Color.argb(80, 0, 0, 0))
        }
        capsuleInner.addView(capsuleIcon)
        capsuleInner.addView(capsuleHint)
        searchCapsuleGlass.setOnLongClickListener {
            capsuleHint.text = "正在刷新…"
            reloadAppsAsync()
            true
        }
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
            isClickable = true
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

        cancelSearch = LiquidGlassFrameLayout(context, 24f, 10f, 14f, .13f, .2f).apply {
            layoutParams = LinearLayout.LayoutParams(IosStyleUtils.dp(context, 48f), LayoutParams.MATCH_PARENT).apply {
                leftMargin = IosStyleUtils.dp(context, 8f)
            }
            contentDescription = "取消搜索"
            addView(TextView(context).apply {
                text = "×"
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                includeFontPadding = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f)
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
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
                invalidateAllLiquidGlass()
            }
        }
    }

    /** Content follows the finger. Only the wallpaper veil uses eased opacity. */
    fun updatePageProgress(progress: Float, screenWidth: Int) {
        val p = progress.coerceIn(0f, 1f)
        val x = (1f - p) * screenWidth
        scrimView.alpha = LibraryMotion.smooth(p)
        backdropView.alpha = scrimView.alpha
        gridLayer.translationX = x
        expandedLayer.translationX = x
        searchLayer.translationX = x
        contextMenuLayer.translationX = x
        invalidateAllLiquidGlass()
    }

    private fun renderSearch(value: Float) {
        val t = value.coerceIn(0f, 1f)
        gridLayer.alpha = 1f - LibraryMotion.smooth(t * 1.7f)
        podScrollView.translationY = IosStyleUtils.dpF(context, 14f) * t
        searchLayer.alpha = LibraryMotion.smooth(t * 1.7f)
        val span = activeSearchGlass.width.takeIf { it > 0 } ?: (width - IosStyleUtils.dp(context, 90f)).coerceAtLeast(1)
        val extra = IosStyleUtils.dpF(context, 54f) * (1f - value)
        activeSearchGlass.pivotX = 0f
        activeSearchGlass.scaleX = (1f + extra / span).coerceIn(.9f, 1.4f)
        // Keep type undistorted while the capsule makes room for the cancel control.
        activeSearchGlass.getChildAt(0)?.apply {
            pivotX = 0f
            scaleX = 1f / activeSearchGlass.scaleX
            translationX = (span * .28f) * (1f - t)
        }
        cancelSearch.alpha = LibraryMotion.smooth((t - .18f) / .82f)
        cancelSearch.scaleX = .55f + .45f * value
        cancelSearch.scaleY = cancelSearch.scaleX
        alphaScrollView.alpha = LibraryMotion.smooth((t - .15f) / .85f)
        alphabetIndex.alpha = alphaScrollView.alpha
        alphaScrollView.translationY = IosStyleUtils.dpF(context, 26f) * (1f - value)
        activeSearchGlass.invalidate()
        cancelSearch.invalidate()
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
            (expandedLayer.running ||
             (searchMotion.running && !isSearchMode) ||
             (menuMotion.running && !isContextMenuOpen))) return true
        return super.dispatchTouchEvent(ev)
    }

    fun dispose() {
        disposed = true
        generation++
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        backdropView.setImageDrawable(null)
        expandedLayer.reset()
        searchMotion.cancel()
        menuMotion.cancel()
    }

    fun invalidateAllLiquidGlass() {
        searchCapsuleGlass.invalidate()
        if (isSearchMode) { activeSearchGlass.invalidate(); cancelSearch.invalidate() }
        menuSurface?.invalidate()
        for (pv in podViews) {
            val row = pv.parent as? View ?: continue
            if (row.bottom >= podScrollView.scrollY && row.top <= podScrollView.scrollY + podScrollView.height) {
                pv.invalidateGlass()
            }
        }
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
                capsuleHint.text = "App 资源库 · $count"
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
        if (isSearchMode) hideKeyboard()
        isContextMenuOpen = false
        isExpandedOpen = false
        isSearchMode = false
        if (expandedLayer.visibility == View.VISIBLE) expandedLayer.reset()
        if (searchLayer.visibility != View.VISIBLE && contextMenuLayer.visibility != View.VISIBLE &&
            !searchMotion.running && !menuMotion.running) {
            podScrollView.scrollTo(0, 0)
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

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != gridWidth && pods.isNotEmpty()) {
            post { if (!disposed && width != gridWidth) rebuildPodGrid() }
        }
    }

    private fun rebuildPodGrid() {
        boundFolder = null
        if (!isExpandedOpen && !expandedLayer.running) {
            expandedIcons.clear()
            expandedGridContainer.removeAllViews()
        }
        podGridContainer.removeAllViews()
        podViews.clear()
        gridWidth = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val sidePad = minOf((gridWidth * .066f).toInt(), IosStyleUtils.dp(context, 29f))
        val colGap = minOf((gridWidth * .046f).toInt(), IosStyleUtils.dp(context, 20f))
        val rowGap = IosStyleUtils.dp(context, 16f)
        val podSize = ((gridWidth - sidePad * 2 - colGap) / 2).coerceAtLeast(1)
        podGridContainer.setPadding(sidePad, IosStyleUtils.dp(context, 5f), sidePad,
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
    }

    private fun openExpandedFolder(pod: AppCategoryPod, anchorPodView: AppLibraryPodView) {
        if (!anchorPodView.isAttachedToWindow || isInSubMode() || expandedLayer.running || searchMotion.running) return
        isExpandedOpen = true
        expandedScrollView.scrollTo(0, 0)
        // Keep only the most recent folder. Removing every row during the final
        // closing frame would force a layout pass through the host launcher.
        if (boundFolder !== pod) {
            bindFolder(pod)
            boundFolder = pod
        }
        expandedLayer.open(anchorPodView, expandedIcons)
    }

    private fun bindFolder(pod: AppCategoryPod) {
        expandedTitleView.text = pod.title
        expandedGridContainer.removeAllViews()
        expandedIcons.clear()
        val cols = 4
        val screenW = width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val contentW = screenW - IosStyleUtils.dp(context, 44f)
        val cellW = contentW / cols
        val iconSize = minOf(IosStyleUtils.dp(context, 56f), cellW - IosStyleUtils.dp(context, 12f)).coerceAtLeast(1)

        var idx = 0
        while (idx < pod.apps.size) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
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
                    expandedIcons.add(iconView)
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
        expandedLayer.close(expandedScrollView.scrollY == 0)
    }

    private fun enterSearchMode(showKeyboard: Boolean) {
        if (isInSubMode() || expandedLayer.running) return
        isSearchMode = true
        if (searchEditText.text.isNullOrEmpty()) rebuildAlphabetList("") else searchEditText.setText("")
        searchLayer.visibility = View.VISIBLE
        searchMotion.snap(0f)
        searchMotion.animate(1f, HeaderSprings.geometry)
        if (showKeyboard) {
            searchEditText.requestFocus()
            searchEditText.post {
                if (isSearchMode && !disposed && isAttachedToWindow) {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(searchEditText, InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
    }

    private fun exitSearchMode() {
        if (!isSearchMode) return
        isSearchMode = false
        hideKeyboard()
        searchEditText.clearFocus()
        searchMotion.animate(0f, HeaderSprings.geometry) {
            searchLayer.visibility = View.GONE
            searchEditText.text?.clear()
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
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER_VERTICAL
            }
            addView(header, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, IosStyleUtils.dp(context, 40f)))
            val line = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val side = IosStyleUtils.dp(context, 42f)
            icon.scaleType = ImageView.ScaleType.CENTER_CROP
            line.addView(icon, LinearLayout.LayoutParams(side, side).apply { rightMargin = inset - side })
            name.apply {
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            line.addView(name, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            addView(line, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, IosStyleUtils.dp(context, 58f)))
            addView(View(context).apply { setBackgroundColor(0x36FFFFFF) },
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
        contextMenuLayer.removeAllViews()
        isContextMenuOpen = true
        contextMenuLayer.visibility = View.VISIBLE

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(90, 10, 15, 23))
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
        val surface = LiquidGlassFrameLayout(context, 25f, 16f, 19f, .18f, .16f).apply {
            addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            IosStyleUtils.applyIosIconShape(this, .11f)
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
        menuMotion.animate(1f, HeaderSprings.geometry)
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
        menuMotion.animate(0f, HeaderSprings.interactive) {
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
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(windowToken, 0)
    }
}
