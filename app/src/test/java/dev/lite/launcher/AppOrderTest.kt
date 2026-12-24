package dev.lite.launcher

import org.junit.Assert
import org.junit.Test
import java.util.Arrays
import java.util.Collections

/**
 * JVM tests for persisted app-order parsing and serialization.
 */
class AppOrderTest {

    @Test
    fun parse_null_isEmpty() {
        val r = AppOrder.parse(null)
        Assert.assertTrue(r.isEmpty())
    }

    @Test
    fun parse_empty_isEmpty() {
        val r = AppOrder.parse("")
        Assert.assertTrue(r.isEmpty())
    }

    @Test
    fun parse_single() {
        val r = AppOrder.parse("com.app.one")
        Assert.assertEquals(1, r.size)
        Assert.assertEquals(Integer.valueOf(0), r["com.app.one"])
    }

    @Test
    fun parse_multipleAssignsAscendingRanks() {
        val r = AppOrder.parse("a,b,c")
        Assert.assertEquals(Integer.valueOf(0), r["a"])
        Assert.assertEquals(Integer.valueOf(1), r["b"])
        Assert.assertEquals(Integer.valueOf(2), r["c"])
    }

    @Test
    fun parse_skipsEmptyTokens() {
        // Dangling commas must not assign a rank to the empty string.
        val r = AppOrder.parse(",a,,b,")
        Assert.assertEquals(2, r.size)
        Assert.assertEquals(Integer.valueOf(0), r["a"])
        Assert.assertEquals(Integer.valueOf(1), r["b"])
        Assert.assertNull(r[""])
    }

    @Test
    fun parse_duplicatesUseFirstOccurrence() {
        val r = AppOrder.parse("a,b,a,c")
        // The first "a" wins; the duplicate is collapsed.
        Assert.assertEquals(Integer.valueOf(0), r["a"])
        Assert.assertEquals(Integer.valueOf(1), r["b"])
        Assert.assertEquals(Integer.valueOf(2), r["c"])
    }

    @Test
    fun serialize_null_isEmpty() {
        Assert.assertEquals("", AppOrder.serialize(null))
    }

    @Test
    fun serialize_empty_isEmpty() {
        Assert.assertEquals("", AppOrder.serialize(Collections.emptyList<String?>()))
    }

    @Test
    fun serialize_single() {
        Assert.assertEquals(
            "com.app.one",
            AppOrder.serialize(Collections.singletonList("com.app.one"))
        )
    }

    @Test
    fun serialize_multipleJoinedWithComma() {
        Assert.assertEquals(
            "a,b,c",
            AppOrder.serialize(Arrays.asList("a", "b", "c"))
        )
    }

    @Test
    fun serialize_skipsNullAndEmptyEntries() {
        // Keep delimiters clean when a list contains holes.
        Assert.assertEquals(
            "a,b",
            AppOrder.serialize(Arrays.asList("a", null, "", "b"))
        )
    }

    @Test
    fun roundTrip_preservesOrder() {
        val stored = AppOrder.serialize(Arrays.asList("z", "a", "m", "k"))
        val parsed = AppOrder.parse(stored)
        Assert.assertEquals(Integer.valueOf(0), parsed["z"])
        Assert.assertEquals(Integer.valueOf(1), parsed["a"])
        Assert.assertEquals(Integer.valueOf(2), parsed["m"])
        Assert.assertEquals(Integer.valueOf(3), parsed["k"])
    }
}
