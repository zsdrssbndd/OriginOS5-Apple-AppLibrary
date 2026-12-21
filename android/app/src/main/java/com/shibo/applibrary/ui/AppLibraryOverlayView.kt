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
import com.shibo.applibrary.config.AppLibraryConfig
import com.shibo.applibrary.model.AppCategoryEngine
import com.shibo.applibrary.model.AppCategoryPod
import com.shibo.applibrary.model.AppEntry
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Full-screen iOS App Library view (100% programmatic, safe to host inside com.bbk.launcher2 DragLayer).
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

    // Background scrim
    private val scrimView: View

    // Layer 1: Main 2-column pod grid + top search capsule
    private val gridLayer: LinearLayout
    private val podScrollView: ScrollView
    private val podGridContainer: LinearLayout

    // Layer 2: Expanded category folder (4-column grid + large title)
    private val expandedLayer: FrameLayout
    private val expandedTitleView: TextView
    private val expandedGridContainer: LinearLayout
    private val expandedScrollView: ScrollView
    private var isExpandedOpen = false

    // Layer 3: Search + A-Z alphabetical list
    private val searchLayer: FrameLayout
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

        // 0. Frosted backdrop tint scrim (pairs with hardware window blur on OriginOS 5)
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

        // Top iOS Search Capsule (centered icon + "App 资源库")
        val searchCapsule = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = IosStyleUtils.createSearchCapsuleDrawable(context)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(context, 44f)
            ).apply {
                leftMargin = IosStyleUtils.dp(context, 18f)
                rightMargin = IosStyleUtils.dp(context, 18f)
                bottomMargin = IosStyleUtils.dp(context, 14f)
            }
            setOnClickListener {
                IosStyleUtils.performTapHaptic(this)
                enterSearchMode(showKeyboard = true)
            }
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
            setTextColor(Color.argb(215, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        searchCapsule.addView(capsuleIcon)
        searchCapsule.addView(capsuleHint)
        gridLayer.addView(searchCapsule)

        // Scrollable 2-Column Category Pods
        podGridContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(
                IosStyleUtils.dp(context, 18f),
                IosStyleUtils.dp(context, 4f),
                IosStyleUtils.dp(context, 18f),
                navBarHeightPx + IosStyleUtils.dp(context, 36f)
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
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_ALWAYS
            clipChildren = true
            clipToPadding = true
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(IosStyleUtils.dp(context, 16f))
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
            setBackgroundColor(Color.argb(56, 8, 10, 18))
            setOnClickListener { closeExpandedFolder() }
        }

        val expandedContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                IosStyleUtils.dp(context, 22f),
                statusBarHeightPx + IosStyleUtils.dp(context, 28f),
                IosStyleUtils.dp(context, 22f),
                navBarHeightPx + IosStyleUtils.dp(context, 28f)
            )
            setOnClickListener { closeExpandedFolder() }
        }

        expandedTitleView = TextView(context).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, Color.argb(90, 0, 0, 0))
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
            setBackgroundColor(Color.argb(72, 10, 12, 20))
        }

        val searchRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, statusBarHeightPx + IosStyleUtils.dp(context, 18f), 0, 0)
        }

        // Top search bar row with EditText + Clear + Cancel
        val searchTopRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                IosStyleUtils.dp(context, 44f)
            ).apply {
                leftMargin = IosStyleUtils.dp(context, 18f)
                rightMargin = IosStyleUtils.dp(context, 16f)
                bottomMargin = IosStyleUtils.dp(context, 10f)
            }
        }

        val activeCapsule = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = IosStyleUtils.createSearchCapsuleDrawable(context)
            setPadding(IosStyleUtils.dp(context, 12f), 0, IosStyleUtils.dp(context, 10f), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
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
            setHintTextColor(Color.argb(170, 255, 255, 255))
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

        activeCapsule.addView(activeSearchIcon)
        activeCapsule.addView(searchEditText)
        activeCapsule.addView(clearSearchBtn)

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

        searchTopRow.addView(activeCapsule)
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
            setBackgroundColor(Color.argb(115, 0, 0, 0))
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

    fun reloadAppsAsync() {
        executor.execute {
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
                    if (dy > IosStyleUtils.dp(context, 56f) && dy > dx * 1.6f) {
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
                onExpandPod = { pod, _ -> openExpandedFolder(pod) }
            )
            row.addView(leftPod)

            if (i + 1 < pods.size) {
                val rightPod = AppLibraryPodView(
                    context = context,
                    pod = pods[i + 1],
                    podSizePx = podSize,
                    iosSquircleIcons = config.iosSquircleIcons,
                    onAppClick = { entry, _ -> launchApp(entry) },
                    onAppLongClick = { entry, anchor -> showContextMenu(entry, anchor) },
                    onExpandPod = { pod, _ -> openExpandedFolder(pod) }
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        leftMargin = colGap
                    }
                }
                row.addView(rightPod)
            }

            podGridContainer.addView(row)
            i += 2
        }
    }

    private fun openExpandedFolder(pod: AppCategoryPod) {
        if (isExpandedOpen) return
        isExpandedOpen = true
        expandedTitleView.text = pod.title
        expandedGridContainer.removeAllViews()
        expandedScrollView.scrollTo(0, 0)

        val cols = 4
        val screenW = resources.displayMetrics.widthPixels
        val contentW = screenW - IosStyleUtils.dp(context, 44f)
        val cellW = contentW / cols
        val iconSize = IosStyleUtils.dp(context, 60f).coerceAtMost(cellW - IosStyleUtils.dp(context, 14f))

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
                        setImageDrawable(entry.icon)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
                        if (config.iosSquircleIcons) {
                            IosStyleUtils.applyIosIconShape(this, 0.225f)
                        }
                        IosStyleUtils.attachPressBounce(this, 0.88f)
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
        }

        // Smooth iOS zoom-in transition
        expandedLayer.visibility = View.VISIBLE
        expandedLayer.alpha = 0f
        expandedLayer.scaleX = 0.88f
        expandedLayer.scaleY = 0.88f

        gridLayer.animate().cancel()
        gridLayer.animate()
            .alpha(0f)
            .scaleX(0.92f)
            .scaleY(0.92f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()

        expandedLayer.animate().cancel()
        expandedLayer.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(260)
            .setInterpolator(DecelerateInterpolator(2.2f))
            .start()
    }

    private fun closeExpandedFolder() {
        if (!isExpandedOpen) return
        isExpandedOpen = false

        expandedLayer.animate().cancel()
        expandedLayer.animate()
            .alpha(0f)
            .scaleX(0.88f)
            .scaleY(0.88f)
            .setDuration(200)
            .setInterpolator(DecelerateInterpolator(2f))
            .withEndAction { expandedLayer.visibility = View.GONE }
            .start()

        gridLayer.animate().cancel()
        gridLayer.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()
    }

    private fun enterSearchMode(showKeyboard: Boolean) {
        if (isSearchMode) return
        isSearchMode = true
        searchEditText.setText("")
        rebuildAlphabetList("")
        alphaScrollView.scrollTo(0, 0)

        searchLayer.visibility = View.VISIBLE
        searchLayer.alpha = 0f
        searchLayer.translationY = IosStyleUtils.dpF(context, 18f)

        gridLayer.animate().cancel()
        gridLayer.animate()
            .alpha(0f)
            .setDuration(180)
            .start()

        searchLayer.animate().cancel()
        searchLayer.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(220)
            .setInterpolator(DecelerateInterpolator(2f))
            .withEndAction {
                if (showKeyboard) {
                    searchEditText.requestFocus()
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(searchEditText, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            .start()
    }

    private fun exitSearchMode() {
        if (!isSearchMode) return
        isSearchMode = false
        hideKeyboard()
        searchEditText.clearFocus()

        searchLayer.animate().cancel()
        searchLayer.animate()
            .alpha(0f)
            .translationY(IosStyleUtils.dpF(context, 14f))
            .setDuration(180)
            .withEndAction {
                searchLayer.visibility = View.GONE
                searchEditText.setText("")
            }
            .start()

        gridLayer.animate().cancel()
        gridLayer.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(200)
            .start()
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

            val iconSize = IosStyleUtils.dp(context, 44f)
            val icon = ImageView(context).apply {
                setImageDrawable(entry.icon)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                    rightMargin = IosStyleUtils.dp(context, 14f)
                }
                if (config.iosSquircleIcons) {
                    IosStyleUtils.applyIosIconShape(this, 0.225f)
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

        // Header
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
            IosStyleUtils.applyIosIconShape(this, 0.225f)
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

        card.scaleX = 0.88f
        card.scaleY = 0.88f
        card.alpha = 0f
        card.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(180)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()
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
