package dev.lite.launcher

import org.junit.Assert.assertEquals
import org.junit.Test

/** JVM tests for drawer geometry, navigation, and move-mode rules. */
class HomeDrawerModelTest {

    private fun list(n: Int): MutableList<String> =
        MutableList(n) { "p$it" }

    // Home-count hygiene

    @Test
    fun cols_isSix() {
        assertEquals(6, HomeDrawerModel.COLS)
    }

    @Test
    fun clamp_bounds() {
        assertEquals(0, HomeDrawerModel.clampHomeCount(-3, 20))
        assertEquals(6, HomeDrawerModel.clampHomeCount(100, 20)) // cap = COLS = 6
        assertEquals(5, HomeDrawerModel.clampHomeCount(5, 20))
        assertEquals(3, HomeDrawerModel.clampHomeCount(5, 3))
        assertEquals(0, HomeDrawerModel.clampHomeCount(5, 0))
    }

    @Test
    fun defaultHomeCount_isFirstSix() {
        assertEquals(6, HomeDrawerModel.defaultHomeCount(20))
        assertEquals(6, HomeDrawerModel.defaultHomeCount(6))
        assertEquals(5, HomeDrawerModel.defaultHomeCount(5))
        assertEquals(0, HomeDrawerModel.defaultHomeCount(0))
    }

    // Geometry

    @Test
    fun geometry_homeFiveThenGrid() {
        // 5 home apps + 20 total → rows 0..3 have lengths 5, 6, 6, 3.
        val size = 20
        val hc = 5
        assertEquals(4, HomeDrawerModel.rowCount(size, hc))
        assertEquals(5, HomeDrawerModel.rowLength(0, size, hc))
        assertEquals(6, HomeDrawerModel.rowLength(1, size, hc))
        assertEquals(6, HomeDrawerModel.rowLength(2, size, hc))
        assertEquals(3, HomeDrawerModel.rowLength(3, size, hc))
        assertEquals(0, HomeDrawerModel.rowOf(4, hc))
        assertEquals(4, HomeDrawerModel.colOf(4, hc))
        assertEquals(1, HomeDrawerModel.rowOf(5, hc))
        assertEquals(0, HomeDrawerModel.colOf(5, hc))
        assertEquals(2, HomeDrawerModel.rowOf(11, hc))
        assertEquals(0, HomeDrawerModel.colOf(11, hc))
        assertEquals(11, HomeDrawerModel.indexAt(2, 0, size, hc))
        assertEquals(-1, HomeDrawerModel.indexAt(3, 3, size, hc)) // last row only 3 wide
        assertEquals(-1, HomeDrawerModel.indexAt(0, 5, size, hc)) // home row only 5 wide
    }

    @Test
    fun geometry_homeFull() {
        val size = 20
        val hc = 6
        assertEquals(4, HomeDrawerModel.rowCount(size, hc)) // 6 + ceil(14/6)=3
        assertEquals(6, HomeDrawerModel.rowLength(0, size, hc))
        assertEquals(6, HomeDrawerModel.rowLength(1, size, hc))
        assertEquals(2, HomeDrawerModel.rowLength(3, size, hc)) // 20-6=14 → 6,6,2
        assertEquals(0, HomeDrawerModel.rowOf(5, hc))
        assertEquals(1, HomeDrawerModel.rowOf(6, hc))
    }

    @Test
    fun geometry_homeZero_plainGrid() {
        val size = 10
        val hc = 0
        assertEquals(0, HomeDrawerModel.nonHomeBaseRow(hc))
        assertEquals(2, HomeDrawerModel.rowCount(size, hc)) // ceil(10/6) = 2
        assertEquals(0, HomeDrawerModel.rowOf(5, hc))
        assertEquals(1, HomeDrawerModel.rowOf(6, hc))
        assertEquals(6, HomeDrawerModel.indexAt(1, 0, size, hc))
    }

    @Test
    fun geometry_allHome_noSecondRow() {
        val size = 5
        val hc = 5
        assertEquals(1, HomeDrawerModel.rowCount(size, hc))
        assertEquals(5, HomeDrawerModel.rowLength(0, size, hc))
        assertEquals(0, HomeDrawerModel.rowLength(1, size, hc))
    }

    @Test
    fun geometry_empty() {
        assertEquals(0, HomeDrawerModel.rowCount(0, 0))
        assertEquals(0, HomeDrawerModel.rowLength(0, 0, 0))
        assertEquals(-1, HomeDrawerModel.indexAt(0, 0, 0, 0))
    }

    // Navigation

    @Test
    fun nav_leftRight_stopsAtRowEdges() {
        val size = 20
        val hc = 5 // row1 = indices 5..10 (cols 0..5)
        assertEquals(5, HomeDrawerModel.navLeft(5, size, hc)) // col0 of row1 → stay
        assertEquals(5, HomeDrawerModel.navLeft(6, size, hc)) // col1 → col0
        assertEquals(7, HomeDrawerModel.navRight(6, size, hc)) // col1 → col2 within row1
        assertEquals(10, HomeDrawerModel.navRight(10, size, hc)) // row1 right edge → stay
        assertEquals(4, HomeDrawerModel.navRight(4, size, hc)) // home right edge (hc=5) → stay
        assertEquals(3, HomeDrawerModel.navLeft(4, size, hc))
    }

    @Test
    fun nav_up_topRowCloses() {
        val size = 20
        val hc = 5
        assertEquals(HomeDrawerModel.CLOSE_DRAWER, HomeDrawerModel.navUp(0, size, hc))
        assertEquals(HomeDrawerModel.CLOSE_DRAWER, HomeDrawerModel.navUp(4, size, hc))
        assertEquals(HomeDrawerModel.CLOSE_DRAWER, HomeDrawerModel.navUp(0, size, 0))
    }

    @Test
    fun nav_up_snapsToShorterHomeRow() {
        val size = 20
        val hc = 5
        // Row1 col5 (index 10) snaps to the last home cell (4).
        assertEquals(4, HomeDrawerModel.navUp(10, size, hc))
        // Row1 col2 (index 7) snaps to home index 2.
        assertEquals(2, HomeDrawerModel.navUp(7, size, hc))
    }

    @Test
    fun nav_down_snapsToShorterLastRow() {
        val size = 20
        val hc = 5 // rows: 5, 6, 6, 3; last row cols 0..2
        // Home col4 (index 4) goes to row1 col4 (index 9).
        assertEquals(9, HomeDrawerModel.navDown(4, size, hc))
        // Row2 col5 snaps to last-row col2 (index 19).
        assertEquals(19, HomeDrawerModel.navDown(16, size, hc))
        // Last row stays put.
        assertEquals(19, HomeDrawerModel.navDown(19, size, hc))
    }

    // Move mode: promote / demote

    @Test
    fun move_promote_appendsToHomeAndIncrements() {
        val order = list(20) // p0..p19
        val hc = 5 // not full → append-grow
        // Index 7 is row1 col2 (p7); UP promotes it to home index 5.
        val r = HomeDrawerModel.moveUp(order, 7, hc)
        assertEquals(6, r.homeCount)
        assertEquals(5, r.index)
        assertEquals("p7", order[5])
        assertEquals("p5", order[6]) // p5, p6 shifted right by one
        assertEquals("p6", order[7])
    }

    @Test
    fun move_promote_fullRow_swapsWithCellAbove() {
        val order = list(20)
        val hc = 6 // home full
        // Index 8 swaps with the home cell directly above (index 2).
        val r = HomeDrawerModel.moveUp(order, 8, hc)
        assertEquals(6, r.homeCount) // home stays full
        assertEquals(2, r.index) // moved app now at home col 2
        assertEquals("p8", order[2]) // moved app in the home slot
        assertEquals("p2", order[8]) // replaced home app → vacated slot
        assertEquals(listOf("p0", "p1", "p8", "p3", "p4", "p5"), order.subList(0, 6))
    }

    @Test
    fun move_demote_decrementsAndLeavesFirstNonHome() {
        val order = list(20)
        val hc = 5
        val r = HomeDrawerModel.moveDown(order, 1, hc)
        assertEquals(4, r.homeCount)
        assertEquals(4, r.index)
        assertEquals("p1", order[4]) // now first non-home app
        assertEquals(listOf("p0", "p2", "p3", "p4"), order.subList(0, 4))
    }

    @Test
    fun move_demote_lastHomeStaysInPlaceConceptually() {
        val order = list(20)
        val hc = 5
        val r = HomeDrawerModel.moveDown(order, 4, hc)
        assertEquals(4, r.homeCount)
        assertEquals(4, r.index)
        assertEquals("p4", order[4])
        assertEquals(list(20), order)
    }

    @Test
    fun move_demoteToZero_thenPromoteBack() {
        val order = list(10)
        val hc = 1
        val d = HomeDrawerModel.moveDown(order, 0, hc)
        assertEquals(0, d.homeCount) // home now empty
        assertEquals(0, d.index)
        // With no home apps, moving the top-row app UP rebuilds the home row.
        val u = HomeDrawerModel.moveUp(order, 0, 0)
        assertEquals(1, u.homeCount)
        assertEquals(0, u.index)
        // Any row-0 app promotes into a new 1-app home row.
        val u2 = HomeDrawerModel.moveUp(list(10), 5, 0)
        assertEquals(1, u2.homeCount)
        assertEquals(0, u2.index)
    }

    @Test
    fun move_leftRight_swapWithinRow() {
        val order = list(20)
        val hc = 5
        val r = HomeDrawerModel.moveRight(order, 1, hc)
        assertEquals(2, r.index)
        assertEquals("p1", order[2])
        assertEquals("p2", order[1])
        val l = HomeDrawerModel.moveLeft(order, 2, hc)
        assertEquals(1, l.index)
        assertEquals(list(20), order) // swapped back
    }

    @Test
    fun move_rightStopsAtRowBoundary() {
        val order = list(20)
        val hc = 5
        // Index 4 is the last home cell; RIGHT must not enter row 1.
        val r = HomeDrawerModel.moveRight(order, 4, hc)
        assertEquals(4, r.index)
        assertEquals(list(20), order)
        // Index 10 is the last cell of row 1; RIGHT must not enter row 2.
        val r2 = HomeDrawerModel.moveRight(order, 10, hc)
        assertEquals(10, r2.index)
        assertEquals(list(20), order)
    }

    @Test
    fun move_verticalSwap_lowerRows() {
        val order = list(30)
        val hc = 5
        // Index 12 (row2 col1) swaps UP with row1 col1 (index 6).
        val r = HomeDrawerModel.moveUp(order, 12, hc)
        assertEquals(6, r.index)
        assertEquals(5, r.homeCount)
        assertEquals("p12", order[6])
        assertEquals("p6", order[12])
    }
}
