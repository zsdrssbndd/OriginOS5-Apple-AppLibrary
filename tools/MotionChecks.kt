package com.shibo.applibrary.ui

import com.shibo.applibrary.model.IconBounds
import kotlin.math.PI
import kotlin.math.abs

/**
 * Deterministic JVM checks covering Mochi spring physics, Kyant0 Liquid Glass optics math,
 * tighter concentric pod geometry, 1:1 push navigation, top pull-down search, per-icon
 * shared-element folder zoom, and real-time blur-out/blur-in search transitions.
 *
 * Compile with MochiMotion.kt, LibraryMotion.kt, and IconBounds.kt, then run main.
 */
fun main() {
    val m = LibraryMotion

    // --- 1. Calibrated Q-elastic Mochi spring physics tokens (feice11/mochi-compose) ---
    val allTokens = listOf(
        MochiMotionTokens.Page to (0.42f to 1.00f),
        MochiMotionTokens.Present to (0.40f to 0.72f),
        MochiMotionTokens.Pop to (0.36f to 0.64f),
        MochiMotionTokens.Control to (0.34f to 0.70f),
        MochiMotionTokens.Settle to (0.28f to 1.00f),
        MochiMotionTokens.QuickSettle to (0.16f to 1.00f),
        MochiMotionTokens.ElasticRebound to (0.32f to 0.72f),
        MochiMotionTokens.Bounce to (0.34f to 0.55f),
        MochiMotionTokens.PressDown to (0.22f to 0.52f),
        MochiMotionTokens.PressRelease to (0.40f to 0.48f)
    )
    for ((spec, expected) in allTokens) {
        val (resp, damp) = expected
        check(abs(spec.response - resp) < 1e-5f)
        check(abs(spec.dampingRatio - damp) < 1e-5f)
        val expectedStiffness = ((2.0 * PI / resp) * (2.0 * PI / resp)).toFloat()
        check(abs(spec.stiffness - expectedStiffness) / expectedStiffness < 1e-4f)
    }

    // Verify exact wiring of LibraryMotion spring roles to Mochi tokens
    check(m.navigation == MochiMotionTokens.Page)
    check(m.folderOpen == MochiMotionTokens.Present)
    check(m.folderClose == MochiMotionTokens.Settle)
    check(m.searchOpen == MochiMotionTokens.Present)
    check(m.searchClose == MochiMotionTokens.Settle)
    check(m.menuOpen == MochiMotionTokens.Pop)
    check(m.menuClose == MochiMotionTokens.QuickSettle)
    check(m.control == MochiMotionTokens.Control)
    check(m.pullDownReturn == MochiMotionTokens.ElasticRebound)
    check(m.overscrollReturn == MochiMotionTokens.ElasticRebound)

    // Critically damped tokens (Page, Settle, QuickSettle) are strictly monotonic from rest (zero overshoot).
    for (spec in listOf(MochiMotionTokens.Page, MochiMotionTokens.Settle, MochiMotionTokens.QuickSettle)) {
        val track = MochiSpringTrack(0f)
        track.spring = spec
        track.target = 1f
        var prev = -1f
        repeat(240) {
            track.advance(1f / 120f)
            check(track.value >= prev - 1e-6f && track.value <= 1f + 1e-6f)
            prev = track.value
        }
        check(track.settled && track.value == 1f)
    }

    // Underdamped Q-elastic tokens exhibit clearly noticeable physical overshoot and clean settle.
    for (spec in listOf(
        MochiMotionTokens.Present,
        MochiMotionTokens.Pop,
        MochiMotionTokens.Control,
        MochiMotionTokens.ElasticRebound,
        MochiMotionTokens.PressDown,
        MochiMotionTokens.PressRelease,
        MochiMotionTokens.Bounce
    )) {
        val track = MochiSpringTrack(0f)
        track.spring = spec
        track.target = 1f
        var peak = 0f
        repeat(480) {
            track.advance(1f / 120f)
            if (track.value > peak) peak = track.value
        }
        check(peak > 1.03f) { "Expected clearly noticeable Q-elastic overshoot for $spec, got peak=$peak" }
        check(track.settled && track.value == 1f)
    }

    // Tactile press-release rebound from pod (0.945f) and icon/pill (0.925f) overshoots past 1.0f cleanly.
    for (pressedScale in listOf(0.945f, 0.925f)) {
        val press = MochiSpringTrack(1f)
        press.spring = MochiMotionTokens.PressDown
        press.target = pressedScale
        repeat(12) { press.advance(1f / 120f) } // ~100ms hold
        press.spring = MochiMotionTokens.PressRelease
        press.target = 1f
        var maxScale = 0f
        repeat(480) {
            press.advance(1f / 120f)
            if (press.value > maxScale) maxScale = press.value
        }
        check(maxScale in 1.008f..1.045f) { "Expected silky jelly rebound past 1.0f, got $maxScale" }
        check(press.settled && press.value == 1f)
    }

    // Pull-down / bottom overscroll ElasticRebound bounces past 0f and settles cleanly at 0f.
    val rebound = MochiSpringTrack(60f)
    rebound.spring = MochiMotionTokens.ElasticRebound
    rebound.target = 0f
    var minBounce = 60f
    repeat(360) {
        rebound.advance(1f / 120f)
        if (rebound.value < minBounce) minBounce = rebound.value
    }
    check(minBounce < -1.5f) { "Expected ElasticRebound bounce past 0, got $minBounce" }
    check(rebound.settled && rebound.value == 0f)

    // Reduce-motion instant snap: snaps cleanly to target with zero velocity in a single step.
    val reduced = MochiSpringTrack(0f)
    reduced.spring = MochiMotionTokens.Present
    reduced.target = 1f
    reduced.advance(1f / 120f, reduceMotion = true)
    check(reduced.settled && reduced.value == 1f && reduced.velocity == 0f)

    // Unclamped spatial overshoot preserved on folder & search spatial curves, while alpha/blur/inset stay clamped.
    val overshootPose = m.folderIconPose(100f, 200f, 60f, 300f, 500f, 160f, 1.02f, alpha = 1.2f)
    check(overshootPose.centerX > 300f && overshootPose.centerY > 500f && overshootPose.size > 160f)
    check(overshootPose.alpha == 1f)
    check(m.folderTitleScale(1.02f) > 1f)
    check(m.folderTitleTranslationY(1.02f, 48f) < 0f)
    check(m.searchGridShift(1.02f, 0f, 72f) > 72f)
    check(m.searchGridScale(1.02f, 1f, 0.935f) < 0.935f)
    check(m.searchGridAlpha(1.02f, 1f) == 0f)
    check(m.searchBlurRadiusPx(1.02f, 0f, 96f) in 0f..96f)
    check(m.searchCapsuleInsetRightPx(1.02f, 168f) in 0f..168f)

    // --- 2. Kyant0/AndroidLiquidGlass optical math & tighter concentric pod geometry ---
    check(m.kyantCircleMap(0f) == 0f && abs(m.kyantCircleMap(1f) - 1f) < 1e-6f)
    var prevCircle = -1f
    for (i in 0..100) {
        val x = i / 100f
        val y = m.kyantCircleMap(x)
        check(y >= prevCircle - 1e-6f && y in 0f..1f)
        prevCircle = y
    }
    check(m.kyantCircleMap(0.5f) < 0.2f) // convex lens profile curves steeply near edge

    // Kyant0 vibrancy() identity at sat=1, neutral gray invariance, and softer natural boost at 1.28-1.30.
    val vibId = m.applyKyantVibrancy(0.30f, 0.65f, 0.42f, saturation = 1f)
    check(abs(vibId.r - 0.30f) < 1e-5f && abs(vibId.g - 0.65f) < 1e-5f && abs(vibId.b - 0.42f) < 1e-5f)
    val grayVib = m.applyKyantVibrancy(0.55f, 0.55f, 0.55f, saturation = 1.30f)
    check(abs(grayVib.r - 0.55f) < 1e-4f && abs(grayVib.g - 0.55f) < 1e-4f && abs(grayVib.b - 0.55f) < 1e-4f)
    val vividGreen = m.applyKyantVibrancy(0.20f, 0.72f, 0.32f, saturation = 1.28f)
    check(vividGreen.g > 0.72f && vividGreen.r < 0.20f && vividGreen.r in 0f..1f && vividGreen.g in 0f..1f && vividGreen.b in 0f..1f)

    // Smaller category pod corner radius (~16.4% of pod width, clamped 24dp-26dp) & concentric harmony.
    for ((podPx, density) in listOf(444 to 3.0f, 444 to 2.75f, 518 to 3.0f, 598 to 3.5f)) {
        val rDp = m.podCornerRadiusDp(podPx, density)
        check(rDp in 24f..26f) { "Expected podCornerRadiusDp in 24..26, got $rDp" }
        val podDp = podPx / density
        val innerPadDp = podDp * m.podInnerPadRatio
        val cellGapDp = podDp * m.podCellGapRatio
        val cellDp = (podDp - innerPadDp * 2f - cellGapDp) / 2f
        val concentricDp = cellDp * m.iosIconCornerRatio + innerPadDp
        // Outer corner radius stays tightly concentric (within 3.5dp) with inner icon corner + padding.
        check(abs(rDp - concentricDp) <= 3.5f) {
            "Concentric mismatch: outer=$rDp vs inner+pad=$concentricDp"
        }
    }

    // Bottom overscroll rubber-band damping monotonicity and asymptotic bound.
    var prevOver = -1f
    for (raw in 0..800 step 20) {
        val s = m.overscrollDampedShift(raw.toFloat(), 156f)
        check(s >= 0f && s < 156f && s > prevOver)
        prevOver = s
    }

    // --- 3. 1:1 horizontal push navigation, reversal, and repeated swipes ---
    check(m.canHandOffToHome(0f, .32f, 135f, 1080, 24))
    check(!m.canHandOffToHome(0f, .32f, 800f, 1080, 24))
    check(!m.canHandOffToHome(0f, .8f, 120f, 1080, 24))
    check(!m.canHandOffToHome(1f, .2f, 135f, 1080, 24))
    check(m.atRestPixel(.0008f, 0f, -.02f, 1080))
    check(!m.atRestPixel(.0008f, 0f, .02f, 1080))
    check(!m.atRestPixel(.0008f, 0f, -.02f, 1440))
    check(!m.atRestPixel(.0008f, 0f, -.02f, 0))
    check(m.reachedEdge(0f, -4f, 0f))
    check(m.reachedEdge(-.01f, -1f, 0f))
    check(m.reachedEdge(1.01f, 3f, 1f))
    check(!m.reachedEdge(.02f, -1f, 0f))
    check(!m.reachedEdge(0f, 1f, 0f))
    check(!m.reachedEdge(.95f, 1f, 1f))
    for (dx in listOf(0f, 5f, 26f, 480f)) check(!m.reverses(0f, dx, 0f, 12))
    check(!m.reverses(0f, -10f, 0f, 12))
    check(!m.reverses(0f, -80f, 250f, 12))
    check(m.reverses(0f, -80f, 5f, 12))
    check(m.reverses(1f, 80f, 5f, 12))
    check(!m.reverses(1f, -80f, 5f, 12))
    for (i in 0..100) {
        val t = i / 100f
        check(abs(m.lerp(622f, 108f, t) - m.lerp(108f, 622f, 1f - t)) < .001f)
        check(abs(m.lerp(60f, 160f, t) - (60 + i)) < .001f)
    }

    // --- 4. Per-icon shared-element folder zoom & reversal continuity ---
    for (i in 0..100) {
        val t = i / 100f
        val big = m.folderIconPose(180f, 340f, 150f, 160f, 480f, 168f, t)
        val bigRev = m.folderIconPose(160f, 480f, 168f, 180f, 340f, 150f, 1f - t)
        check(abs(big.centerX - bigRev.centerX) < 1e-3f)
        check(abs(big.centerY - bigRev.centerY) < 1e-3f)
        check(abs(big.size - bigRev.size) < 1e-3f)
        val mini = m.folderIconPose(410f, 520f, 64f, 680f, 480f, 168f, t)
        check(mini.size in 63.99f..168.01f)
        if (i == 0) check(abs(mini.size - 64f) < 1e-3f)
        if (i == 100) check(abs(mini.size - 168f) < 1e-3f)
    }

    check(m.folderGridScale(0f) == 1f && abs(m.folderGridScale(1f) - m.folderGridMinScale) < 1e-5f)
    check(m.folderGridAlpha(0f) == 1f && m.folderGridAlpha(0.55f) == 0f && m.folderGridAlpha(1f) == 0f)
    check(m.folderGridAlpha(0.25f) in 0.4f..0.7f)
    check(m.folderBackdropAlpha(0f) == 0f && m.folderBackdropAlpha(1f) == 1f)
    var prevGridScale = 2f
    var prevGridAlpha = 2f
    for (i in 0..100) {
        val t = i / 100f
        val gs = m.folderGridScale(t)
        val ga = m.folderGridAlpha(t)
        check(gs <= prevGridScale + 1e-6f && gs in m.folderGridMinScale..1f)
        check(ga <= prevGridAlpha + 1e-6f && ga in 0f..1f)
        prevGridScale = gs
        prevGridAlpha = ga
    }

    check(m.folderLabelAlpha(0f, false) == 0f && m.folderLabelAlpha(0.38f, false) == 0f)
    check(m.folderLabelAlpha(0.60f, false) in 0.3f..0.6f)
    check(m.folderLabelAlpha(0.85f, false) == 1f && m.folderLabelAlpha(1f, false) == 1f)
    check(m.folderLabelAlpha(1f, true) == 1f)
    check(m.folderLabelAlpha(0.82f, true) in 0.3f..0.7f)
    check(m.folderLabelAlpha(0.65f, true) == 0f && m.folderLabelAlpha(0f, true) == 0f)
    check(m.folderTitleAlpha(0.25f, false) == 0f && m.folderTitleAlpha(0.85f, false) == 1f)
    check(m.folderTitleAlpha(1f, true) == 1f && m.folderTitleAlpha(0.55f, true) == 0f)
    check(m.folderTitleScale(0f) < 1f && m.folderTitleScale(1f) == 1f)
    check(m.folderTitleTranslationY(0f, 48f) == 48f && m.folderTitleTranslationY(1f, 48f) == 0f)
    check(m.folderOverflowAlpha(0f, false) == 0f && m.folderOverflowAlpha(0.05f, false) == 0f)
    check(m.folderOverflowAlpha(0.235f, false) in 0.4f..0.6f)
    check(m.folderOverflowAlpha(0.42f, false) == 1f)
    check(m.folderOverflowAlpha(1f, true) == 1f && m.folderOverflowAlpha(0.25f, true) == 0f)

    for (revT in listOf(0.15f, 0.35f, 0.50f, 0.72f, 0.90f)) {
        val lblOpen = m.folderLabelAlpha(revT, false)
        val lblRevClose = m.folderLabelAlpha(revT, true, anchorT = revT, anchorAlpha = lblOpen)
        check(abs(lblOpen - lblRevClose) < 1e-5f)
        check(m.folderLabelAlpha(0f, true, anchorT = revT, anchorAlpha = lblOpen) == 0f)

        val ttlOpen = m.folderTitleAlpha(revT, false)
        val ttlRevClose = m.folderTitleAlpha(revT, true, anchorT = revT, anchorAlpha = ttlOpen)
        check(abs(ttlOpen - ttlRevClose) < 1e-5f)
        check(m.folderTitleAlpha(0f, true, anchorT = revT, anchorAlpha = ttlOpen) == 0f)

        val ovfOpen = m.folderOverflowAlpha(revT, false)
        val ovfRevClose = m.folderOverflowAlpha(revT, true, anchorT = revT, anchorAlpha = ovfOpen)
        check(abs(ovfOpen - ovfRevClose) < 1e-5f)
        check(m.folderOverflowAlpha(0f, true, anchorT = revT, anchorAlpha = ovfOpen) == 0f)

        val lblClose = m.folderLabelAlpha(revT, true)
        val lblRevOpen = m.folderLabelAlpha(revT, false, anchorT = revT, anchorAlpha = lblClose)
        check(abs(lblClose - lblRevOpen) < 1e-5f)
        check(m.folderLabelAlpha(1f, false, anchorT = revT, anchorAlpha = lblClose) == 1f)
    }

    // Mochi folder open (Present) -> mid-flight close (Settle) -> reopen (Present) velocity-preserving continuity.
    for (fps in listOf(60, 90, 120, 144)) {
        val rev = MochiSpringTrack(0f)
        rev.spring = m.folderOpen
        rev.target = 1f
        repeat(fps / 10) { rev.advance(1f / fps) } // ~100ms mid-open
        val midPos = rev.value
        val midVel = rev.velocity
        check(midPos in 0.30f..0.70f && midVel > 0f)
        rev.spring = m.folderClose
        rev.target = 0f
        check(rev.value == midPos && rev.velocity == midVel)
        repeat(fps / 10) { rev.advance(1f / fps) } // ~100ms mid-close
        val midClosePos = rev.value
        val midCloseVel = rev.velocity
        check(midClosePos < midPos && midCloseVel < 0f)
        rev.spring = m.folderOpen
        rev.target = 1f
        check(rev.value == midClosePos && rev.velocity == midCloseVel)
        repeat(fps * 3) { rev.advance(1f / fps); check(rev.value.isFinite()) }
        check(rev.settled && rev.value == 1f)
    }

    // IconBounds checks
    val pixels = IntArray(100 * 100)
    check(IconBounds.find(pixels, 100) == null)
    for (pad in listOf(0, 3, 10, 25)) {
        pixels.fill(0x12000000)
        for (y in 25 until 75) for (x in pad until 100 - pad) pixels[y * 100 + x] = -1
        val box = checkNotNull(IconBounds.find(pixels, 100))
        check(box.left == pad && box.top == 25 && box.bottom == 75 && box.right == 100 - pad)
        check(abs(box.width * box.scale - 100f) < .001f)
        check(box.height == 50)
    }

    // 1:1 push drag & multi-refresh-rate invariance checks
    check(m.drag(.43f, 0f, 1080) == .43f)
    check(m.drag(0f, -540f, 1080) == .5f)
    check(m.drag(1f, 540f, 1080) == .5f)
    check(m.drag(.1f, 200f, 1080) == 0f)
    check(m.drag(.8f, -500f, 1080) == 1f)
    check(m.destination(.14f, .2f, 0f, false) == 0f)
    check(m.destination(.14f, 1.8f, 0f, false) == 1f)
    check(m.destination(.91f, -2.5f, 0f, false) == 0f)
    check(m.destination(.31f, 1.5f, 1f, false) == 1f)
    check(m.destination(.96f, 2f, 0f, true) == 0f)
    check(m.destination(.05f, -3f, 1f, true) == 1f)
    check(m.smooth(0f) == 0f && m.smooth(1f) == 1f)
    check(m.parallax == 1f)
    for (w in listOf(360, 720, 1080, 1440)) {
        for (i in 0..w) {
            val p = m.drag(.0f, -i.toFloat(), w)
            check(abs(m.drag(p, i.toFloat(), w)) < 1e-5f)
            check(m.smooth(p) in 0f..1f)
            val desktopRight = w + m.desktopOffset(p, w)
            val libraryLeft = (1f - p) * w
            check(abs(desktopRight - libraryLeft) < 1e-3f)
        }
        check(m.desktopOffset(0f, w) == 0f)
        check(m.desktopOffset(1f, w) == -w.toFloat())
    }
    for (fps in listOf(60, 90, 120, 144)) {
        for (secondDownMs in listOf(0, 16, 50, 90, 180, 240)) {
            val close = MochiSpringTrack(.35f)
            close.snapTo(.35f, -3.5f)
            close.spring = m.navigation
            close.target = 0f
            repeat(fps * 3) { frame ->
                if (frame == fps * secondDownMs / 1000) {
                    check(m.canHandOffToHome(close.target, close.value, 135f, 1080, 24))
                    check(!m.reverses(close.target, 185f, 3f, 12))
                    check(m.reverses(close.target, -185f, 3f, 12))
                }
                close.advance(1f / fps)
            }
            check(close.settled && close.value == 0f)
        }
        for (spec in listOf(
            MochiMotionTokens.Page,
            MochiMotionTokens.Present,
            MochiMotionTokens.Pop,
            MochiMotionTokens.Control,
            MochiMotionTokens.Settle,
            MochiMotionTokens.QuickSettle,
            MochiMotionTokens.ElasticRebound,
            MochiMotionTokens.PressDown,
            MochiMotionTokens.PressRelease
        )) {
            val t = MochiSpringTrack(.13f)
            t.spring = spec
            t.target = 1f
            repeat(fps / 12) { t.advance(1f / fps) }
            val v = t.velocity
            val position = t.value
            check(position in .13f..1.35f)
            t.target = 0f
            check(t.velocity == v && t.value == position)
            repeat(fps * 4) { t.advance(1f / fps); check(t.value.isFinite()) }
            check(t.settled && t.value == 0f)
            t.snapTo(.5f, 1.8f)
            t.target = 1f
            repeat(fps * 4) { t.advance(1f / fps) }
            check(t.settled && t.value == 1f)
        }
    }
    val states = listOf(60, 90, 120, 144).map { rate ->
        val t = MochiSpringTrack(0f)
        t.spring = m.navigation
        t.target = 1f
        repeat(rate / 6) { t.advance(1f / rate) }
        t.value
    }
    check(states.max() - states.min() < 0.00001f)

    // --- 5. Top pull-down-to-search & real-time blur-out/blur-in search transition checks ---
    check(m.canArmPullDownToSearch(1f, false, false, 240f, 2400, 126f, inHeaderZone = true, atScrollTop = false))
    check(m.canArmPullDownToSearch(0.995f, false, false, 700f, 2400, 126f, inHeaderZone = false, atScrollTop = true))
    check(!m.canArmPullDownToSearch(0.95f, false, false, 240f, 2400, 126f, inHeaderZone = true, atScrollTop = false))
    check(!m.canArmPullDownToSearch(0f, false, false, 700f, 2400, 126f, inHeaderZone = false, atScrollTop = true))
    check(!m.canArmPullDownToSearch(1f, true, false, 240f, 2400, 126f, inHeaderZone = true, atScrollTop = false))
    check(!m.canArmPullDownToSearch(1f, false, true, 240f, 2400, 126f, inHeaderZone = true, atScrollTop = false))
    check(!m.canArmPullDownToSearch(1f, false, false, 900f, 2400, 126f, inHeaderZone = false, atScrollTop = false))
    check(!m.canArmPullDownToSearch(1f, false, false, 40f, 2400, 126f, inHeaderZone = true, atScrollTop = true))
    check(!m.canArmPullDownToSearch(1f, false, false, 125f, 2400, 126f, inHeaderZone = true, atScrollTop = true))
    check(m.canArmPullDownToSearch(1f, false, false, 126f, 2400, 126f, inHeaderZone = true, atScrollTop = true))

    check(m.isPullDownIntent(0f, 30f, 24))
    check(m.isPullDownIntent(18f, 30f, 24))
    check(!m.isPullDownIntent(0f, 20f, 24))
    check(!m.isPullDownIntent(25f, 30f, 24))
    check(!m.isPullDownIntent(0f, -40f, 24))
    check(!m.isPullDownIntent(60f, 10f, 24))
    check(m.cancelsPullDownArm(0f, -30f, 24))
    check(m.cancelsPullDownArm(30f, 0f, 24))
    check(m.cancelsPullDownArm(30f, 28f, 24))
    check(m.cancelsPullDownArm(-30f, 30f, 24))
    check(!m.cancelsPullDownArm(0f, 30f, 24))
    check(!m.cancelsPullDownArm(10f, 10f, 24))

    val maxShift = 96f
    val threshold = 132f
    var prevShift = -1f
    for (raw in 0..800 step 10) {
        val s = m.pullDownDampedShift(raw.toFloat(), maxShift)
        check(s >= 0f && s < maxShift)
        check(s > prevShift)
        prevShift = s
    }
    check(m.pullDownDampedShift(-50f, maxShift) == 0f)
    check(m.pullDownDampedShift(0f, maxShift) == 0f)
    check(m.pullDownReadiness(0f, threshold) == 0f)
    check(abs(m.pullDownReadiness(threshold * 0.5f, threshold) - 0.5f) < 1e-5f)
    check(m.pullDownReadiness(threshold, threshold) == 1f)
    check(m.pullDownReadiness(threshold * 2f, threshold) == 1f)
    check(!m.shouldTriggerPullDownSearch(threshold - 1f, threshold, cancelled = false))
    check(m.shouldTriggerPullDownSearch(threshold, threshold, cancelled = false))
    check(m.shouldTriggerPullDownSearch(threshold * 2f, threshold, cancelled = false))
    check(!m.shouldTriggerPullDownSearch(threshold * 2f, threshold, cancelled = true))

    val restV = m.pullDownVisualsFromShift(0f, threshold, maxShift)
    check(restV.podShiftPx == 0f && restV.podScale == 1f && restV.podAlpha == 1f)
    check(restV.capsuleShiftPx == 0f && restV.capsuleInnerScale == 1f && restV.capsuleGlowAlpha == 0f)
    val midShift = m.pullDownDampedShift(threshold * 1.4f, maxShift)
    val midV = m.pullDownVisualsFromShift(midShift, threshold, maxShift)
    check(midV.podShiftPx == midShift && midV.podScale < 1f && midV.podAlpha < 1f)
    check(midV.capsuleShiftPx > 0f && midV.capsuleInnerScale > 1f && midV.capsuleGlowAlpha > 0f)
    check(abs(m.searchGridShift(0f, midV.podShiftPx, 72f) - midV.podShiftPx) < 1e-4f)
    check(abs(m.searchGridScale(0f, midV.podScale) - midV.podScale) < 1e-4f)
    check(abs(m.searchGridAlpha(0f, midV.podAlpha) - midV.podAlpha) < 1e-4f)
    check(m.searchGridShift(1f, midV.podShiftPx, 72f) > midV.podShiftPx)
    check(m.searchGridScale(1f, midV.podScale) < midV.podScale)
    check(m.searchGridAlpha(1f, midV.podAlpha) == 0f)
    check(m.searchGridShift(0f, 0f, 72f) == 0f)
    check(m.searchGridScale(0f, 1f) == 1f)
    check(m.searchGridAlpha(0f, 1f) == 1f)

    val maxSearchBlur = 96f
    val maxPreviewBlur = 30f
    check(m.pullDownBlurRadiusPx(0f, maxPreviewBlur) == 0f)
    check(abs(m.pullDownBlurRadiusPx(1f, maxPreviewBlur) - maxPreviewBlur) < 1e-4f)
    check(m.searchBlurRadiusPx(0f, 0f, maxSearchBlur) == 0f)
    check(abs(m.searchBlurRadiusPx(1f, 0f, maxSearchBlur) - maxSearchBlur) < 1e-4f)
    val handoffBlur = m.pullDownBlurRadiusPx(midV.readiness, maxPreviewBlur)
    check(handoffBlur > 0f && handoffBlur <= maxPreviewBlur)
    check(abs(m.searchBlurRadiusPx(0f, handoffBlur, maxSearchBlur) - handoffBlur) < 1e-4f)
    check(abs(m.searchBlurRadiusPx(1f, handoffBlur, maxSearchBlur) - maxSearchBlur) < 1e-4f)
    var prevSearchBlur = -1f
    var prevInset = -1f
    var prevCancelAlpha = -1f
    for (i in 0..100) {
        val t = i / 100f
        val b = m.searchBlurRadiusPx(t, 0f, maxSearchBlur)
        check(b >= prevSearchBlur - 1e-5f && b in 0f..maxSearchBlur + 1e-4f)
        prevSearchBlur = b

        val inset = m.searchCapsuleInsetRightPx(t, 168f)
        check(inset >= prevInset - 1e-5f && inset in 0f..168.01f)
        prevInset = inset

        val ca = m.searchCancelAlpha(t)
        check(ca >= prevCancelAlpha - 1e-5f && ca in 0f..1f)
        prevCancelAlpha = ca
    }
    check(m.searchCapsuleInsetRightPx(0f, 168f) == 0f && abs(m.searchCapsuleInsetRightPx(1f, 168f) - 168f) < 1e-4f)
    check(m.searchCancelAlpha(0f) == 0f && m.searchCancelAlpha(1f) == 1f)
    check(abs(m.searchCancelSlidePx(0f, 66f) - 66f) < 1e-4f && m.searchCancelSlidePx(1f, 66f) == 0f)
    check(m.folderGridBlurRadiusPx(0f, 42f) == 0f)
    check(m.folderGridBlurRadiusPx(0.30f, 42f) > 10f)
    check(m.folderGridBlurRadiusPx(0.60f, 42f) == 0f && m.folderGridBlurRadiusPx(1f, 42f) == 0f)
    check(m.scrollUnderTopVeilAlpha(0, 108f) == 0f && m.scrollUnderTopVeilAlpha(-10, 108f) == 0f)
    check(m.scrollUnderTopVeilAlpha(54, 108f) in 0.45f..0.55f)
    check(m.scrollUnderTopVeilAlpha(108, 108f) == 1f && m.scrollUnderTopVeilAlpha(500, 108f) == 1f)

    println("Motion checks passed: Mochi spring tokens (overshoot/monotonicity/retargeting/reduce-motion), Kyant0 optics math (circleMap/vibrancy), tighter concentric pod radius (24-26dp), 1:1 push, pull-down search, per-icon folder zoom, and blur-out/blur-in.")
}
