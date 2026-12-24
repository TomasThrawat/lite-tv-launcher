package dev.lite.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Arrays
import java.util.Collections
import java.util.HashMap
import java.util.LinkedHashSet

/**
 * JVM tests for KeymapStore's visitor-based parse and array-based serialize APIs.
 */
class KeymapStoreTest {

    /** Mirror curated keycodes without depending on Android's KeyEvent. */
    companion object {
        private val CURATED = intArrayOf(183, 184, 185, 186, 82, 175)
    }

    // ─── parseKeyMap ─────────────────────────────────────────────────────

    @Test
    fun parseKeyMap_null_emptyAndNotDropped() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap(null, CURATED, out::put)
        assertTrue(out.isEmpty())
        assertFalse(dropped)
    }

    @Test
    fun parseKeyMap_empty_emptyAndNotDropped() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap("", CURATED, out::put)
        assertTrue(out.isEmpty())
        assertFalse(dropped)
    }

    @Test
    fun parseKeyMap_singleAccepted() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap("183=com.app.red", CURATED, out::put)
        assertEquals(1, out.size)
        assertEquals("com.app.red", out[183])
        assertFalse(dropped)
    }

    @Test
    fun parseKeyMap_multipleAccepted() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap(
            "183=com.app.red,184=com.app.green,82=com.app.menu",
            CURATED, out::put
        )
        assertEquals(3, out.size)
        assertEquals("com.app.red", out[183])
        assertEquals("com.app.green", out[184])
        assertEquals("com.app.menu", out[82])
        assertFalse(dropped)
    }

    @Test
    fun parseKeyMap_uncuratedKeycodeDropped() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap("999=com.app.x,183=com.app.red", CURATED, out::put)
        assertEquals(1, out.size)
        assertEquals("com.app.red", out[183])
        assertNull(out[999])
        assertTrue("dropped flag should be set when an uncurated key is filtered", dropped)
    }

    @Test
    fun parseKeyMap_corruptIntegerDropped() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap("abc=com.app.x,183=com.app.red", CURATED, out::put)
        assertEquals(1, out.size)
        assertEquals("com.app.red", out[183])
        assertTrue(dropped)
    }

    @Test
    fun parseKeyMap_missingEqualsDropped() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap("garbage,183=com.app.red", CURATED, out::put)
        assertEquals(1, out.size)
        assertTrue(dropped)
    }

    @Test
    fun parseKeyMap_emptyPackageDroppedAndFlagged() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap("183=,184=com.app.green", CURATED, out::put)
        assertEquals(1, out.size)
        assertEquals("com.app.green", out[184])
        assertNull(out[183])
        assertTrue("empty-package entry should set dropped flag", dropped)
    }

    @Test
    fun parseKeyMap_trailingCommaTolerated() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap("183=com.app.red,", CURATED, out::put)
        assertEquals(1, out.size)
        assertFalse(dropped)
    }

    @Test
    fun parseKeyMap_doubleCommaTolerated() {
        val out = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap(
            "183=com.app.red,,184=com.app.green",
            CURATED, out::put
        )
        assertEquals(2, out.size)
        assertFalse(dropped)
    }

    // ─── serializeKeyMap ────────────────────────────────────────────────

    @Test
    fun serializeKeyMap_emptyArrays_emptyString() {
        assertEquals("", KeymapStore.serializeKeyMap(intArrayOf(), emptyArray()))
    }

    @Test
    fun serializeKeyMap_null_emptyString() {
        assertEquals("", KeymapStore.serializeKeyMap(null, null))
        assertEquals("", KeymapStore.serializeKeyMap(intArrayOf(), null))
        assertEquals("", KeymapStore.serializeKeyMap(null, emptyArray()))
    }

    @Test
    fun serializeKeyMap_single() {
        assertEquals(
            "183=com.app.red",
            KeymapStore.serializeKeyMap(intArrayOf(183), arrayOf("com.app.red"))
        )
    }

    @Test
    fun serializeKeyMap_multiple() {
        assertEquals(
            "183=com.app.red,184=com.app.green",
            KeymapStore.serializeKeyMap(
                intArrayOf(183, 184),
                arrayOf("com.app.red", "com.app.green")
            )
        )
    }

    @Test
    fun serializeKeyMap_skipsNullAndEmptyPackages() {
        assertEquals(
            "183=com.app.red,184=com.app.green",
            KeymapStore.serializeKeyMap(
                intArrayOf(183, 999, 1000, 184),
                arrayOf("com.app.red", null, "", "com.app.green")
            )
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun serializeKeyMap_lengthMismatchThrows() {
        KeymapStore.serializeKeyMap(intArrayOf(183, 184), arrayOf("com.app.red"))
    }

    // ─── parseHiddenApps ────────────────────────────────────────────────

    @Test
    fun parseHiddenApps_null_empty() {
        val out = LinkedHashSet<String>()
        KeymapStore.parseHiddenApps(null, out::add)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parseHiddenApps_empty_empty() {
        val out = LinkedHashSet<String>()
        KeymapStore.parseHiddenApps("", out::add)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parseHiddenApps_basic() {
        val out = LinkedHashSet<String>()
        KeymapStore.parseHiddenApps("a,b,c", out::add)
        assertEquals(3, out.size)
        assertTrue(out.contains("a"))
        assertTrue(out.contains("b"))
        assertTrue(out.contains("c"))
    }

    @Test
    fun parseHiddenApps_skipsBlankTokens() {
        val out = LinkedHashSet<String>()
        KeymapStore.parseHiddenApps(",a,,b,", out::add)
        assertEquals(2, out.size)
        assertTrue(out.contains("a"))
        assertTrue(out.contains("b"))
    }

    // ─── serializeHiddenApps ───────────────────────────────────────────

    @Test
    fun serializeHiddenApps_null_emptyString() {
        assertEquals("", KeymapStore.serializeHiddenApps(null))
    }

    @Test
    fun serializeHiddenApps_empty_emptyString() {
        assertEquals("", KeymapStore.serializeHiddenApps(Collections.emptyList()))
    }

    @Test
    fun serializeHiddenApps_basic() {
        assertEquals(
            "a,b,c",
            KeymapStore.serializeHiddenApps(Arrays.asList("a", "b", "c"))
        )
    }

    @Test
    fun serializeHiddenApps_skipsNullAndEmpty() {
        assertEquals(
            "a,b",
            KeymapStore.serializeHiddenApps(Arrays.asList("a", null, "", "b"))
        )
    }

    // ─── round-trips ─────────────────────────────────────────────────────

    @Test
    fun hiddenApps_roundTrip_preservesAllPackages() {
        val stored = KeymapStore.serializeHiddenApps(Arrays.asList("z.app", "a.app", "m.app"))
        val parsed = LinkedHashSet<String>()
        KeymapStore.parseHiddenApps(stored, parsed::add)
        assertEquals(3, parsed.size)
        assertTrue(parsed.contains("z.app"))
        assertTrue(parsed.contains("a.app"))
        assertTrue(parsed.contains("m.app"))
    }

    @Test
    fun keyMap_roundTrip_preservesEntries() {
        val stored = KeymapStore.serializeKeyMap(
            intArrayOf(183, 82, 184),
            arrayOf("com.app.red", "com.app.menu", "com.app.green")
        )
        val parsed = HashMap<Int, String>()
        val dropped = KeymapStore.parseKeyMap(stored, CURATED, parsed::put)
        assertFalse(dropped)
        assertEquals(3, parsed.size)
        assertEquals("com.app.red", parsed[183])
        assertEquals("com.app.menu", parsed[82])
        assertEquals("com.app.green", parsed[184])
    }

    // ─── isCurated ────────────────────────────────────────────────────

    @Test
    fun isCurated_presentAndAbsent() {
        assertTrue(KeymapStore.isCurated(183, CURATED))
        assertTrue(KeymapStore.isCurated(82, CURATED))
        assertFalse(KeymapStore.isCurated(999, CURATED))
        assertFalse(KeymapStore.isCurated(0, CURATED))
    }

    @Test
    fun isCurated_nullArrayFalse() {
        assertFalse(KeymapStore.isCurated(183, null))
    }

    @Test
    fun isCurated_emptyArrayFalse() {
        assertFalse(KeymapStore.isCurated(183, intArrayOf()))
    }
}
