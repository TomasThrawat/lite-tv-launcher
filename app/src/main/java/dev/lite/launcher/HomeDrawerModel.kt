package dev.lite.launcher

import java.util.Collections
import kotlin.math.max
import kotlin.math.min

/**
 * Geometry, D-pad navigation and reordering for the drawer: row 0 holds the
 * home apps, the rest wrap in rows of [COLS]. Android-free for JVM tests.
 */
internal object HomeDrawerModel {

    const val COLS = 6
    const val CLOSE_DRAWER = -1

    class MoveResult(@JvmField val homeCount: Int, @JvmField val index: Int)

    @JvmStatic
    fun clampHomeCount(homeCount: Int, size: Int): Int = homeCount.coerceIn(0, defaultHomeCount(size))

    @JvmStatic
    fun defaultHomeCount(size: Int): Int = min(COLS, max(0, size))

    @JvmStatic
    fun nonHomeBaseRow(homeCount: Int): Int = if (homeCount > 0) 1 else 0

    @JvmStatic
    fun rowCount(size: Int, homeCount: Int): Int {
        val home = clampHomeCount(homeCount, size)
        if (size <= 0) return 0
        val nonHome = size - home
        val base = nonHomeBaseRow(home)
        return if (nonHome <= 0) base else base + (nonHome + COLS - 1) / COLS
    }

    @JvmStatic
    fun rowOf(index: Int, homeCount: Int): Int =
        if (homeCount > 0 && index < homeCount) 0
        else nonHomeBaseRow(homeCount) + (index - homeCount) / COLS

    @JvmStatic
    fun colOf(index: Int, homeCount: Int): Int =
        if (homeCount > 0 && index < homeCount) index else (index - homeCount) % COLS

    @JvmStatic
    fun rowLength(row: Int, size: Int, homeCount: Int): Int {
        val home = clampHomeCount(homeCount, size)
        if (size <= 0 || row < 0 || row >= rowCount(size, home)) return 0
        if (home > 0 && row == 0) return home
        return min(COLS, size - firstIndexOfRow(row, home))
    }

    @JvmStatic
    fun firstIndexOfRow(row: Int, homeCount: Int): Int =
        if (homeCount > 0 && row == 0) 0
        else homeCount + (row - nonHomeBaseRow(homeCount)) * COLS

    @JvmStatic
    fun indexAt(row: Int, col: Int, size: Int, homeCount: Int): Int {
        val home = clampHomeCount(homeCount, size)
        if (col < 0 || col >= COLS || col >= rowLength(row, size, home)) return -1
        return firstIndexOfRow(row, home) + col
    }

    @JvmStatic
    fun navLeft(index: Int, size: Int, homeCount: Int): Int {
        val home = clampHomeCount(homeCount, size)
        if (index <= 0) return index
        return if (colOf(index, home) > 0) index - 1 else index
    }

    @JvmStatic
    fun navRight(index: Int, size: Int, homeCount: Int): Int {
        val home = clampHomeCount(homeCount, size)
        if (index < 0) return 0
        if (index >= size - 1) return index
        val sameRow = colOf(index + 1, home) != 0 && rowOf(index + 1, home) == rowOf(index, home)
        return if (sameRow) index + 1 else index
    }

    @JvmStatic
    fun navUp(index: Int, size: Int, homeCount: Int): Int {
        val home = clampHomeCount(homeCount, size)
        if (size <= 0) return CLOSE_DRAWER
        if (index < 0) return 0
        val row = rowOf(index, home)
        if (row == 0) return CLOSE_DRAWER
        val len = rowLength(row - 1, size, home)
        if (len <= 0) return CLOSE_DRAWER
        return indexAt(row - 1, min(colOf(index, home), len - 1), size, home)
    }

    @JvmStatic
    fun navDown(index: Int, size: Int, homeCount: Int): Int {
        val home = clampHomeCount(homeCount, size)
        if (index < 0) return 0
        if (size <= 0) return index
        val row = rowOf(index, home) + 1
        val len = rowLength(row, size, home)
        if (len <= 0) return index
        return indexAt(row, min(colOf(index, home), len - 1), size, home)
    }

    @JvmStatic
    fun <T> moveLeft(order: MutableList<T>, index: Int, homeCount: Int): MoveResult {
        val home = clampHomeCount(homeCount, order.size)
        if (index > 0 && colOf(index, home) > 0) {
            Collections.swap(order, index, index - 1)
            return MoveResult(home, index - 1)
        }
        return MoveResult(home, index)
    }

    @JvmStatic
    fun <T> moveRight(order: MutableList<T>, index: Int, homeCount: Int): MoveResult {
        val home = clampHomeCount(homeCount, order.size)
        if (index >= 0 && index < order.size - 1 && rowOf(index + 1, home) == rowOf(index, home)) {
            Collections.swap(order, index, index + 1)
            return MoveResult(home, index + 1)
        }
        return MoveResult(home, index)
    }

    /** UP promotes into the home row while it has room, else swaps with the cell above. */
    @JvmStatic
    fun <T> moveUp(order: MutableList<T>, index: Int, homeCount: Int): MoveResult {
        val home = clampHomeCount(homeCount, order.size)
        if (index < 0 || order.isEmpty()) return MoveResult(home, max(0, index))
        val row = rowOf(index, home)
        if (home == 0 && row == 0) {
            order.add(0, order.removeAt(index))
            return MoveResult(1, 0)
        }
        if (row == 0) return MoveResult(home, index)
        if (row == nonHomeBaseRow(home) && home < COLS) {
            order.add(home, order.removeAt(index))
            return MoveResult(home + 1, home)
        }
        return swapInto(order, index, home, row - 1)
    }

    /** DOWN demotes a home app, else swaps with the cell below. */
    @JvmStatic
    fun <T> moveDown(order: MutableList<T>, index: Int, homeCount: Int): MoveResult {
        val home = clampHomeCount(homeCount, order.size)
        if (index < 0 || order.isEmpty()) return MoveResult(home, max(0, index))
        val row = rowOf(index, home)
        if (home > 0 && row == 0) {
            order.add(home - 1, order.removeAt(index))
            return MoveResult(home - 1, home - 1)
        }
        return swapInto(order, index, home, row + 1)
    }

    private fun <T> swapInto(order: MutableList<T>, index: Int, home: Int, row: Int): MoveResult {
        val len = rowLength(row, order.size, home)
        if (len <= 0) return MoveResult(home, index)
        val target = indexAt(row, min(colOf(index, home), len - 1), order.size, home)
        if (target >= 0 && target != index) {
            Collections.swap(order, index, target)
            return MoveResult(home, target)
        }
        return MoveResult(home, index)
    }
}
