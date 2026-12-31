package dev.xscrollguard.vision

// Adapted from NoXXX vision/Tiles.kt at fdb1f105 (GPL-3.0); see NOTICE.md.

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Square pieces of a window for a closer second look: shrunk about 3x to the model's size, where the
 * whole of a tall phone window is shrunk about 7x.
 */
object Tiles {
    data class Tile(val x: Int, val y: Int, val size: Int)

    /**
     * Squares as wide as the window's short edge, spaced evenly along the long one so that they overlap.
     * None when the window is already near square.
     */
    fun squares(w: Int, h: Int): List<Tile> {
        val size = min(w, h)
        val long = max(w, h)
        if (size <= 0 || long < size * MIN_ASPECT) return emptyList()
        val count = ceil(long.toFloat() / size).toInt().coerceIn(2, MAX_TILES)
        val step = (long - size).toFloat() / (count - 1)
        return (0 until count).map { i ->
            val offset = (i * step).toInt().coerceAtMost(long - size)
            if (h >= w) Tile(0, offset, size) else Tile(offset, 0, size)
        }
    }

    private const val MIN_ASPECT = 1.3f
    private const val MAX_TILES = 4
}
