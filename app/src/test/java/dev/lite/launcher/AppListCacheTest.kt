package dev.lite.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.ArrayList
import java.util.Collections
import java.util.LinkedHashMap

/** JVM tests for AppListCache's text format. */
class AppListCacheTest {
    private class E(
        private val p: String?,
        private val l: String?,
        private val c: String?
    ) : AppListCache.Entry {
        override fun pkg(): String? = p
        override fun label(): String? = l
        override fun activityClass(): String? = c
    }

    private fun capture(contents: String?): Map<String, Array<String>> {
        val out = LinkedHashMap<String, Array<String>>()
        val ok = AppListCache.parse(contents) { pkg, label, cls ->
            out[pkg] = arrayOf(label, cls)
        }
        if (!ok && out.isNotEmpty()) {
            throw AssertionError("parse returned false but visitor was called")
        }
        return out
    }

    @Test
    fun parse_null_returnsFalse() {
        val out = capture(null)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_empty_returnsFalse() {
        val out = capture("")
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_badMagic_returnsFalse() {
        val contents = "WHAT\n1\n0\n"
        val out = capture(contents)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_unsupportedVersion_returnsFalse() {
        val contents = AppListCache.MAGIC + "\n999\n0\n"
        val out = capture(contents)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_negativeCount_returnsFalse() {
        val contents = AppListCache.MAGIC + "\n" + AppListCache.VERSION + "\n-1\n"
        val out = capture(contents)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_truncatedHeader_returnsFalse() {
        val contents = AppListCache.MAGIC
        val out = capture(contents)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_truncatedEntry_returnsFalseAndEmitsNothing() {
        val contents = AppListCache.MAGIC + "\n" + AppListCache.VERSION + "\n2\n" +
            "com.app.one\nApp One\ncom.app.one.Main\n"
        val out = capture(contents)
        assertTrue("partial cache must produce zero entries", out.isEmpty())
    }

    @Test
    fun parse_emptyPackage_returnsFalse() {
        val contents = AppListCache.MAGIC + "\n" + AppListCache.VERSION + "\n1\n" +
            "\nApp One\ncom.app.one.Main\n"
        val out = capture(contents)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_emptyClass_returnsFalse() {
        val contents = AppListCache.MAGIC + "\n" + AppListCache.VERSION + "\n1\n" +
            "com.app.one\nApp One\n\n"
        val out = capture(contents)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_emptyLabel_returnsFalse() {
        val contents = AppListCache.MAGIC + "\n" + AppListCache.VERSION + "\n1\n" +
            "com.app.one\n\ncom.app.one.Main\n"
        val out = capture(contents)
        assertTrue(out.isEmpty())
    }

    @Test
    fun parse_singleEntry_emitted() {
        val contents = AppListCache.MAGIC + "\n" + AppListCache.VERSION + "\n1\n" +
            "com.app.one\nApp One\ncom.app.one.MainActivity\n"
        val out = capture(contents)
        assertEquals(1, out.size)
        val e = out["com.app.one"]!!
        assertEquals("App One", e[0])
        assertEquals("com.app.one.MainActivity", e[1])
    }

    @Test
    fun parse_multipleEntries_emittedInOrder() {
        val contents = AppListCache.MAGIC + "\n" + AppListCache.VERSION + "\n3\n" +
            "a.app\nA App\na.app.Main\n" +
            "b.app\nB App\nb.app.Main\n" +
            "c.app\nC App\nc.app.Main\n"
        val out = capture(contents)
        assertEquals(3, out.size)
        val keys = out.keys.toTypedArray()
        assertEquals("a.app", keys[0])
        assertEquals("b.app", keys[1])
        assertEquals("c.app", keys[2])
    }

    @Test
    fun parse_windowsLineEndings_tolerated() {
        val contents = AppListCache.MAGIC + "\r\n" + AppListCache.VERSION + "\r\n1\r\n" +
            "com.app\r\nLabel\r\ncom.app.Main\r\n"
        val out = capture(contents)
        assertEquals(1, out.size)
        assertEquals("Label", out["com.app"]!![0])
    }

    @Test
    fun parse_zeroCount_emitsNothingButReturnsFalse() {
        val contents = AppListCache.MAGIC + "\n" + AppListCache.VERSION + "\n0\n"
        val called = booleanArrayOf(false)
        val ok = AppListCache.parse(contents) { _, _, _ -> called[0] = true }
        assertFalse("zero entries should return false", ok)
        assertFalse("visitor must not be called for zero-count file", called[0])
    }

    @Test
    fun serialize_null_emptyString() {
        assertEquals("", AppListCache.serialize(null))
    }

    @Test
    fun serialize_empty_emptyString() {
        assertEquals("", AppListCache.serialize(Collections.emptyList()))
    }

    @Test
    fun serialize_skipsNullAndIncompleteEntries() {
        val entries = ArrayList<AppListCache.Entry?>()
        entries.add(E("good", "Good", "good.Main"))
        entries.add(null)
        entries.add(E(null, "X", "x.Main"))
        entries.add(E("", "X", "x.Main"))
        entries.add(E("p", null, "p.Main"))
        entries.add(E("p2", "", "p.Main"))
        entries.add(E("p3", "P3", null))
        entries.add(E("p4", "P4", ""))
        entries.add(E("ok2", "Ok2", "ok2.Main"))

        val s = AppListCache.serialize(entries)
        val out = capture(s)
        assertEquals(2, out.size)
        assertEquals("Good", out["good"]!![0])
        assertEquals("Ok2", out["ok2"]!![0])
    }

    @Test
    fun serialize_sanitisesNewlinesInLabels() {
        val s = AppListCache.serialize(
            Collections.singletonList(E("p", "Line1\nLine2", "p.Main"))
        )
        val out = capture(s)
        assertEquals(1, out.size)
        assertEquals("Line1 Line2", out["p"]!![0])
    }

    @Test
    fun serialize_sanitisesCarriageReturnsInLabels() {
        val s = AppListCache.serialize(
            Collections.singletonList(E("p", "Line1\rLine2", "p.Main"))
        )
        val out = capture(s)
        assertEquals("Line1 Line2", out["p"]!![0])
    }

    @Test
    fun serialize_sanitisesMixedCRLF() {
        val s = AppListCache.serialize(
            Collections.singletonList(E("p", "Line1\r\nLine2", "p.Main"))
        )
        val out = capture(s)
        assertEquals("Line1  Line2", out["p"]!![0])
    }

    @Test
    fun roundTrip_typicalAppList() {
        val entries = ArrayList<AppListCache.Entry?>()
        entries.add(E("com.android.tv.settings", "Settings", "com.android.tv.settings.MainActivity"))
        entries.add(E("com.netflix.ninja", "Netflix", "com.netflix.ninja.MainActivity"))
        entries.add(E("com.spotify.tv.android", "Spotify", "com.spotify.tv.android.SpotifyTVActivity"))
        entries.add(E("org.videolan.vlc", "VLC", "org.videolan.vlc.gui.video.VideoPlayerActivity"))

        val s = AppListCache.serialize(entries)
        val out = capture(s)
        assertEquals(4, out.size)
        assertEquals("Netflix", out["com.netflix.ninja"]!![0])
        assertEquals("com.netflix.ninja.MainActivity", out["com.netflix.ninja"]!![1])
        assertEquals("VLC", out["org.videolan.vlc"]!![0])
    }

    @Test
    fun roundTrip_unicodeLabels() {
        val entries = ArrayList<AppListCache.Entry?>()
        entries.add(E("jp.app", "アプリ", "jp.app.Main"))
        entries.add(E("zh.app", "应用", "zh.app.Main"))
        entries.add(E("ar.app", "تطبيق", "ar.app.Main"))
        entries.add(E("emoji", "🚀 Launcher", "emoji.Main"))

        val s = AppListCache.serialize(entries)
        val out = capture(s)
        assertEquals(4, out.size)
        assertEquals("アプリ", out["jp.app"]!![0])
        assertEquals("应用", out["zh.app"]!![0])
        assertEquals("تطبيق", out["ar.app"]!![0])
        assertEquals("🚀 Launcher", out["emoji"]!![0])
    }

    @Test
    fun roundTrip_pipeDelimiterCharsInLabels() {
        val s = AppListCache.serialize(
            Collections.singletonList(E("p", "Foo|Bar|Baz", "p.Main"))
        )
        val out = capture(s)
        assertEquals("Foo|Bar|Baz", out["p"]!![0])
    }

    @Test
    fun roundTrip_largeAppList() {
        val entries = ArrayList<AppListCache.Entry?>()
        for (i in 0 until 200) {
            entries.add(E("com.app.$i", "App $i", "com.app.$i.Main"))
        }
        val s = AppListCache.serialize(entries)
        val out = capture(s)
        assertEquals(200, out.size)
        assertEquals("App 0", out["com.app.0"]!![0])
        assertEquals("App 199", out["com.app.199"]!![0])
    }

    @Test
    fun sanitiseLine_null_emptyString() {
        assertEquals("", AppListCache.sanitiseLine(null))
    }

    @Test
    fun sanitiseLine_empty_unchanged() {
        assertEquals("", AppListCache.sanitiseLine(""))
    }

    @Test
    fun sanitiseLine_noWhitespace_returnsSameInstance() {
        val input = "Hello World"
        val result = AppListCache.sanitiseLine(input)
        assertTrue("fast-path should return identical instance", result === input)
    }

    @Test
    fun sanitiseLine_internalNewline_replacedWithSpace() {
        assertEquals("Foo Bar", AppListCache.sanitiseLine("Foo\nBar"))
    }

    @Test
    fun sanitiseLine_leadingNewline_replacedWithSpace() {
        assertEquals(" Foo", AppListCache.sanitiseLine("\nFoo"))
    }

    @Test
    fun sanitiseLine_trailingNewline_replacedWithSpace() {
        assertEquals("Foo ", AppListCache.sanitiseLine("Foo\n"))
    }
}
