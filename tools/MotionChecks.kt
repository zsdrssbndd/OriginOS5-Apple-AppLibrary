package com.shibo.applibrary.ui

import io.github.neoruaa.glasmio.scaffold.HeaderSprings
import io.github.neoruaa.glasmio.scaffold.HeaderTrack
import kotlin.math.abs
import com.shibo.applibrary.model.IconBounds

/** JVM checks. Compile with HeaderMotion.kt, IconBounds.kt and LibraryMotion.kt, then run this file's main. */
fun main() {
    val m = LibraryMotion
    // Second right swipe starts on the exposed home screen while the old page is settling.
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
    // A tap, second right swipe or vertical move must not stop a pending dismissal.
    for (dx in listOf(0f, 5f, 26f, 480f)) check(!m.reverses(0f, dx, 0f, 12))
    check(!m.reverses(0f, -10f, 0f, 12))
    check(!m.reverses(0f, -80f, 250f, 12))
    check(m.reverses(0f, -80f, 5f, 12))
    check(m.reverses(1f, 80f, 5f, 12))
    check(!m.reverses(1f, -80f, 5f, 12))
    check(m.folderOpen.bounce == 0f && m.folderClose.bounce == 0f)
    check(m.folderOpen.damping == 1f && m.folderClose.damping == 1f)
    for (i in 0..100) {
        val t = i / 100f
        check(abs(m.lerp(622f, 108f, t) - m.lerp(108f, 622f, 1f - t)) < .001f)
        check(abs(m.lerp(60f, 160f, t) - (60 + i)) < .001f)
    }

    // Per-icon shared-element folder zoom: large icons, 2x2 mini icons, overflow icons.
    for (i in 0..100) {
        val t = i / 100f
        // Large icon: subtle size change + direct flight
        val big = m.folderIconPose(180f, 340f, 150f, 160f, 480f, 168f, t)
        val bigRev = m.folderIconPose(160f, 480f, 168f, 180f, 340f, 150f, 1f - t)
        check(abs(big.centerX - bigRev.centerX) < 1e-3f)
        check(abs(big.centerY - bigRev.centerY) < 1e-3f)
        check(abs(big.size - bigRev.size) < 1e-3f)
        // Mini 2x2 icon: independent scale-up from mini size (64px) to expanded icon size (168px)
        val mini = m.folderIconPose(410f, 520f, 64f, 680f, 480f, 168f, t)
        check(mini.size in 63.99f..168.01f)
        if (i == 0) check(abs(mini.size - 64f) < 1e-3f)
        if (i == 100) check(abs(mini.size - 168f) < 1e-3f)
    }

    // Background App Library grid depth scale (1.0 -> 0.89) & early fade (first ~54%).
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

    // Staggered opacity choreography: icon labels, category title, overflow icons.
    check(m.folderLabelAlpha(0f, false) == 0f && m.folderLabelAlpha(0.38f, false) == 0f)
    check(m.folderLabelAlpha(0.60f, false) in 0.3f..0.6f)
    check(m.folderLabelAlpha(0.85f, false) == 1f && m.folderLabelAlpha(1f, false) == 1f)
    // On close, icon labels fade out first (1.0 -> 0.65).
    check(m.folderLabelAlpha(1f, true) == 1f)
    check(m.folderLabelAlpha(0.82f, true) in 0.3f..0.7f)
    check(m.folderLabelAlpha(0.65f, true) == 0f && m.folderLabelAlpha(0f, true) == 0f)

    // Category title: fades in & rises/scales during mid-to-late open (0.25 -> 0.85), fades out early on close (1.0 -> 0.55).
    check(m.folderTitleAlpha(0.25f, false) == 0f && m.folderTitleAlpha(0.85f, false) == 1f)
    check(m.folderTitleAlpha(1f, true) == 1f && m.folderTitleAlpha(0.55f, true) == 0f)
    check(m.folderTitleScale(0f) < 1f && m.folderTitleScale(1f) == 1f)
    check(m.folderTitleTranslationY(0f, 48f) == 48f && m.folderTitleTranslationY(1f, 48f) == 0f)

    // Overflow icons: ramp quickly on open (0.05 -> 0.42), fade out early on close (0.85 -> 0.25).
    check(m.folderOverflowAlpha(0f, false) == 0f && m.folderOverflowAlpha(0.05f, false) == 0f)
    check(m.folderOverflowAlpha(0.235f, false) in 0.4f..0.6f)
    check(m.folderOverflowAlpha(0.42f, false) == 1f)
    check(m.folderOverflowAlpha(1f, true) == 1f && m.folderOverflowAlpha(0.25f, true) == 0f)

    // Mid-flight reversal continuity for staged alphas (zero alpha jump when reversing at any t).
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

        // Reverse from close back to open at revT
        val lblClose = m.folderLabelAlpha(revT, true)
        val lblRevOpen = m.folderLabelAlpha(revT, false, anchorT = revT, anchorAlpha = lblClose)
        check(abs(lblClose - lblRevOpen) < 1e-5f)
        check(m.folderLabelAlpha(1f, false, anchorT = revT, anchorAlpha = lblClose) == 1f)
    }

    // Critically damped folder springs: monotonic zero-wobble open/close, ~340ms visual settle, continuous reversal.
    for (fps in listOf(60, 90, 120, 144)) {
        val openTrack = HeaderTrack(0f)
        openTrack.spring = m.folderOpen
        openTrack.target = 1f
        var prev = -1f
        var visualSettleMs = -1
        for (frame in 1..(fps * 2)) {
            openTrack.advance(1f / fps)
            check(openTrack.value >= prev - 1e-6f && openTrack.value <= 1f + 1e-6f)
            prev = openTrack.value
            if (visualSettleMs < 0 && openTrack.value >= 0.985f) {
                visualSettleMs = frame * 1000 / fps
            }
        }
        check(openTrack.settled && openTrack.value == 1f)
        check(visualSettleMs in 260..390)

        // Mid-flight open -> close -> reopen reversal preserves exact position & velocity with zero NaN/wobble.
        val rev = HeaderTrack(0f)
        rev.spring = m.folderOpen
        rev.target = 1f
        repeat(fps / 10) { rev.advance(1f / fps) } // ~100ms mid-open
        val midPos = rev.value
        val midVel = rev.velocity
        check(midPos in 0.45f..0.75f && midVel > 0f)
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
        repeat(fps * 2) { rev.advance(1f / fps); check(rev.value.isFinite() && rev.value in 0f..1f) }
        check(rev.settled && rev.value == 1f)
    }
    val pixels = IntArray(100 * 100)
    check(IconBounds.find(pixels, 100) == null)
    for (pad in listOf(0, 3, 10, 25)) {
        pixels.fill(0x12000000) // weak shadow outside a non-square glyph
        for (y in 25 until 75) for (x in pad until 100 - pad) pixels[y * 100 + x] = -1
        val box = checkNotNull(IconBounds.find(pixels, 100))
        check(box.left == pad && box.top == 25 && box.bottom == 75 && box.right == 100 - pad)
        check(abs(box.width * box.scale - 100f) < .001f)
        check(box.height == 50)
    }
    println("Passed: repeated swipes, reversal threshold, per-icon spring folder zoom & reversal, alpha bounds.")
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
            // 1:1 push: desktop right edge meets incoming App Library left edge with zero overlap.
            val desktopRight = w + m.desktopOffset(p, w)
            val libraryLeft = (1f - p) * w
            check(abs(desktopRight - libraryLeft) < 1e-3f)
        }
        check(m.desktopOffset(0f, w) == 0f)
        check(m.desktopOffset(1f, w) == -w.toFloat())
    }
    for (fps in listOf(60, 90, 120, 144)) {
        for (secondDownMs in listOf(0, 16, 50, 90, 180, 240)) {
            val close = HeaderTrack(.35f)
            close.snap(.35f, -3.5f)
            close.spring = m.navigation
            close.target = 0f
            repeat(fps * 2) { frame ->
                if (frame == fps * secondDownMs / 1000) {
                    check(m.canHandOffToHome(close.target, close.value, 135f, 1080, 24))
                    check(!m.reverses(close.target, 185f, 3f, 12))
                    check(m.reverses(close.target, -185f, 3f, 12))
                }
                close.advance(1f / fps)
            }
            check(close.settled && close.value == 0f)
        }
        for (spec in listOf(m.navigation, HeaderSprings.geometry, HeaderSprings.interactive, HeaderSprings.returning)) {
            val t = HeaderTrack(.13f)
            t.spring = spec
            t.target = 1f
            repeat(fps / 12) { t.advance(1f / fps) }
            val v = t.velocity
            val position = t.value
            check(position in .13f..1.05f)
            t.target = 0f
            check(t.velocity == v && t.value == position)
            repeat(fps * 2) { t.advance(1f / fps); check(t.value.isFinite()) }
            check(t.settled && t.value == 0f)
            t.snap(.5f, 1.8f)
            t.target = 1f
            repeat(fps * 2) { t.advance(1f / fps) }
            check(t.settled && t.value == 1f)
        }
    }
    val states = listOf(60, 90, 120, 144).map { rate ->
        val t = HeaderTrack(0f)
        t.spring = m.navigation
        t.target = 1f
        repeat(rate / 6) { t.advance(1f / rate) }
        t.value
    }
    check(states.max() - states.min() < 0.00001f)

    // In-page App Library top pull-down-to-search checks (settled grid mode only).
    // 1. Scope & top status-bar guard zone checks
    check(m.canArmPullDownToSearch(1f, false, false, 240f, 2400, 126f, inHeaderZone = true, atScrollTop = false))
    check(m.canArmPullDownToSearch(0.995f, false, false, 700f, 2400, 126f, inHeaderZone = false, atScrollTop = true))
    check(!m.canArmPullDownToSearch(0.95f, false, false, 240f, 2400, 126f, inHeaderZone = true, atScrollTop = false))
    check(!m.canArmPullDownToSearch(0f, false, false, 700f, 2400, 126f, inHeaderZone = false, atScrollTop = true))
    check(!m.canArmPullDownToSearch(1f, true, false, 240f, 2400, 126f, inHeaderZone = true, atScrollTop = false))
    check(!m.canArmPullDownToSearch(1f, false, true, 240f, 2400, 126f, inHeaderZone = true, atScrollTop = false))
    // Scrolled down in pod list (not header, not at top) must NOT arm pull-down-to-search so list scrolls back up normally.
    check(!m.canArmPullDownToSearch(1f, false, false, 900f, 2400, 126f, inHeaderZone = false, atScrollTop = false))
    // Top system status-bar guard zone must NEVER arm pull-down-to-search (preserves Notification/Control Center).
    check(!m.canArmPullDownToSearch(1f, false, false, 40f, 2400, 126f, inHeaderZone = true, atScrollTop = true))
    check(!m.canArmPullDownToSearch(1f, false, false, 125f, 2400, 126f, inHeaderZone = true, atScrollTop = true))
    check(m.canArmPullDownToSearch(1f, false, false, 126f, 2400, 126f, inHeaderZone = true, atScrollTop = true))

    // 2. Intent & disarm direction checks (right-swipe close and upward scroll stay unblocked; bottom upward swipe never triggers)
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

    // 3. Damping curve monotonicity, bounds & threshold trigger checks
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

    // 4. Seamless transition handoff & rest continuity checks
    val restV = m.pullDownVisualsFromShift(0f, threshold, maxShift)
    check(restV.podShiftPx == 0f && restV.podScale == 1f && restV.podAlpha == 1f)
    check(restV.capsuleShiftPx == 0f && restV.capsuleInnerScale == 1f && restV.capsuleGlowAlpha == 0f)
    val midShift = m.pullDownDampedShift(threshold * 1.4f, maxShift)
    val midV = m.pullDownVisualsFromShift(midShift, threshold, maxShift)
    check(midV.podShiftPx == midShift && midV.podScale < 1f && midV.podAlpha < 1f)
    check(midV.capsuleShiftPx > 0f && midV.capsuleInnerScale > 1f && midV.capsuleGlowAlpha > 0f)
    // At t=0 of search open, handoff matches dragged pre-transition frame with zero jump.
    check(abs(m.searchGridShift(0f, midV.podShiftPx, 72f) - midV.podShiftPx) < 1e-4f)
    check(abs(m.searchGridScale(0f, midV.podScale) - midV.podScale) < 1e-4f)
    check(abs(m.searchGridAlpha(0f, midV.podAlpha) - midV.podAlpha) < 1e-4f)
    // Open progresses monotonically further down, receding & fading to 0.
    check(m.searchGridShift(1f, midV.podShiftPx, 72f) > midV.podShiftPx)
    check(m.searchGridScale(1f, midV.podScale) < midV.podScale)
    check(m.searchGridAlpha(1f, midV.podAlpha) == 0f)
    // Reverse close (handoff reset to rest) lands at exact rest when t == 0.
    check(m.searchGridShift(0f, 0f, 72f) == 0f)
    check(m.searchGridScale(0f, 1f) == 1f)
    check(m.searchGridAlpha(0f, 1f) == 1f)

    // 5. iOS 27 Real-time RenderEffect blur-out / blur-in search transition & pull-down pre-blur handoff
    val maxSearchBlur = 96f
    val maxPreviewBlur = 30f
    check(m.pullDownBlurRadiusPx(0f, maxPreviewBlur) == 0f)
    check(abs(m.pullDownBlurRadiusPx(1f, maxPreviewBlur) - maxPreviewBlur) < 1e-4f)
    check(m.searchBlurRadiusPx(0f, 0f, maxSearchBlur) == 0f)
    check(abs(m.searchBlurRadiusPx(1f, 0f, maxSearchBlur) - maxSearchBlur) < 1e-4f)
    // Seamless handoff: pull-down pre-blur at release matches searchBlurRadiusPx(t = 0) with zero jump.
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

    // Folder background grid depth blur: 0 at rest, active mid-flight, clears to 0 once grid is fully faded.
    check(m.folderGridBlurRadiusPx(0f, 42f) == 0f)
    check(m.folderGridBlurRadiusPx(0.30f, 42f) > 10f)
    check(m.folderGridBlurRadiusPx(0.60f, 42f) == 0f && m.folderGridBlurRadiusPx(1f, 42f) == 0f)

    // Scroll-under top status-bar frost veil monotonicity.
    check(m.scrollUnderTopVeilAlpha(0, 108f) == 0f && m.scrollUnderTopVeilAlpha(-10, 108f) == 0f)
    check(m.scrollUnderTopVeilAlpha(54, 108f) in 0.45f..0.55f)
    check(m.scrollUnderTopVeilAlpha(108, 108f) == 1f && m.scrollUnderTopVeilAlpha(500, 108f) == 1f)

    // 6. Glasmio v0.1.7 recovered QuartzCore maxLuma + chroma-preserving attenuation checks
    // Regular light (maxLuma = 1f) preserves pure white & all colors identically.
    check(abs(m.glassMaxLumaGain(1f, 1f) - 1f) < 1e-5f)
    val whiteId = m.applyMaxLumaChroma(1f, 1f, 1f, 1f)
    check(abs(whiteId.r - 1f) < 1e-4f && abs(whiteId.g - 1f) < 1e-4f && abs(whiteId.b - 1f) < 1e-4f)
    // Search pill (maxLuma = 0.72f) and dark recipes (0.6f, 0.35f) cap pure white at exact maxLuma.
    for (ml in listOf(0.72f, 0.60f, 0.35f)) {
        val capped = m.applyMaxLumaChroma(1f, 1f, 1f, ml)
        check(abs(capped.r - ml) < 1e-4f && abs(capped.g - ml) < 1e-4f && abs(capped.b - ml) < 1e-4f)
        val black = m.applyMaxLumaChroma(0f, 0f, 0f, ml)
        check(black.r == 0f && black.g == 0f && black.b == 0f)
    }
    // Bright green icon (FaceTime-like) passing behind floating search pill keeps vivid green chroma while attenuating luma.
    val greenIn = Triple(0.15f, 0.88f, 0.32f)
    val greenY = m.glassLuminance(greenIn.first, greenIn.second, greenIn.third)
    val greenGain = m.glassMaxLumaGain(greenY, 0.72f)
    check(greenGain in 0.75f..0.85f && m.glassMaxLumaChromaBoost(greenGain) > 1.04f)
    val greenOut = m.applyMaxLumaChroma(greenIn.first, greenIn.second, greenIn.third, 0.72f)
    val greenOutY = m.glassLuminance(greenOut.r, greenOut.g, greenOut.b)
    check(greenOutY < greenY && greenOut.g > greenOut.r * 3f && greenOut.g > greenOut.b * 2f)

    println("Motion checks passed: 4 widths, 4 refresh rates, 4 spring profiles, drag/reversal/cancel, top pull-down-to-search, iOS 27 blur-out/blur-in & Glasmio v0.1.7 maxLuma optics.")
}
