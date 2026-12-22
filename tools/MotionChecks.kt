package com.shibo.applibrary.ui

import io.github.neoruaa.glasmio.scaffold.HeaderSprings
import io.github.neoruaa.glasmio.scaffold.HeaderTrack
import kotlin.math.abs

/** JVM checks. Compile with HeaderMotion.kt and LibraryMotion.kt, then run this file's main. */
fun main() {
    val m = LibraryMotion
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
