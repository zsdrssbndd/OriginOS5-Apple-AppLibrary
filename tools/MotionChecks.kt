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
    check(m.folderDuration(0f, 1f) == 260L && m.folderDuration(.5f, 0f) == 130L)
    check(m.folderDuration(0f, 0f) == 0L)
    for (i in 0..100) {
        val t = i / 100f
        check(abs(m.lerp(622f, 108f, t) - m.lerp(108f, 622f, 1f - t)) < .001f)
        check(abs(m.lerp(60f, 160f, t) - (60 + i)) < .001f)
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
    println("Passed: repeated swipes, reversal threshold, linear folder geometry, alpha bounds.")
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
    for (w in listOf(360, 720, 1080, 1440)) {
        for (i in 0..w) {
            val p = m.drag(.0f, -i.toFloat(), w)
            check(abs(m.drag(p, i.toFloat(), w)) < 1e-5f)
            check(m.smooth(p) in 0f..1f)
        }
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
    println("Motion checks passed: 4 widths, 4 refresh rates, 4 spring profiles, drag/reversal/cancel.")
}
