package com.shibo.applibrary.model

/** Exclude transparent padding and faint shadows. Right and bottom are exclusive. */
internal class IconBounds(val left: Int, val top: Int, val right: Int, val bottom: Int, size: Int) {
    val width = right - left
    val height = bottom - top
    val scale = size.toFloat() / maxOf(width, height)

    companion object {
        fun find(pixels: IntArray, size: Int): IconBounds? {
            var left = size
            var top = size
            var right = 0
            var bottom = 0
            for (y in 0 until size) {
                val row = y * size
                for (x in 0 until size) {
                    if ((pixels[row + x] ushr 24) < 32) continue
                    left = minOf(left, x)
                    top = minOf(top, y)
                    right = maxOf(right, x + 1)
                    bottom = y + 1
                }
            }
            if (right <= left || bottom <= top) return null
            return IconBounds(left, top, right, bottom, size)
        }
    }
}
