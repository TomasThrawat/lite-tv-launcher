package dev.lite.launcher

import android.content.ComponentName
import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files

/**
 * Cold-start cache for the app shelf: package, label and activity class per app,
 * so the next start can paint before the PackageManager scan finishes.
 * ResolveInfo is not cached.
 *
 * Format (UTF-8, line based): MAGIC, VERSION, count, then pkg/label/class per entry.
 * Writes go to a .tmp sibling and are renamed on success.
 * parse/serialize have no Android types so JVM tests can exercise them.
 */
internal object AppListCache {

    const val FILE_NAME = "applist.cache"
    const val TMP_NAME = "applist.cache.tmp"
    const val MAGIC = "BLAC"

    /** Bumped only when the on-disk shape changes; old caches are then rejected. */
    const val VERSION = 1

    /** Guards against a corrupt count line. */
    private const val MAX_ENTRIES = 10_000

    /** Same prefix as [AppInfo.tvInput]. */
    private const val TVINPUT_PKG_PREFIX = "tvinput://"

    /** A TV input has no activity class, but the format needs a non-empty field. */
    private const val TVINPUT_CLASS_PLACEHOLDER = "tvinput"

    interface Entry {
        fun pkg(): String?
        fun label(): String?
        fun activityClass(): String?
    }

    fun interface Visitor {
        fun accept(pkg: String, label: String, activityClass: String)
    }

    /** All or nothing: the visitor is not called when this returns false. */
    @JvmStatic
    fun parse(contents: String?, visitor: Visitor): Boolean {
        if (contents == null || contents.length < MAGIC.length) return false
        var pos = 0
        fun nextLine(): String? {
            var eol = contents.indexOf('\n', pos)
            if (eol < 0) return null
            val next = eol + 1
            if (eol > pos && contents[eol - 1] == '\r') eol--
            val line = contents.substring(pos, eol)
            pos = next
            return line
        }
        if (nextLine() != MAGIC) return false
        if (nextLine()?.toIntOrNull() != VERSION) return false
        val count = nextLine()?.toIntOrNull() ?: return false
        if (count < 0 || count > MAX_ENTRIES) return false
        val staged = ArrayList<Array<String>>()
        for (i in 0 until count) {
            val pkg = nextLine() ?: return false
            val label = nextLine() ?: return false
            val cls = nextLine() ?: return false
            if (pkg.isEmpty() || cls.isEmpty() || label.isEmpty()) return false
            staged.add(arrayOf(pkg, label, cls))
        }
        for (e in staged) visitor.accept(e[0], e[1], e[2])
        return staged.isNotEmpty()
    }

    /** Returns "" when there is nothing valid to write. */
    @JvmStatic
    fun serialize(entries: Iterable<Entry?>?): String {
        if (entries == null) return ""
        val valid = entries.filterNotNull().filter {
            !it.pkg().isNullOrEmpty() && !it.activityClass().isNullOrEmpty() &&
                !it.label().isNullOrEmpty()
        }
        if (valid.isEmpty()) return ""
        val sb = StringBuilder(64 + valid.size * 64)
        sb.append(MAGIC).append('\n')
        sb.append(VERSION).append('\n')
        sb.append(valid.size).append('\n')
        for (e in valid) {
            sb.append(e.pkg()).append('\n')
            sb.append(sanitiseLine(e.label())).append('\n')
            sb.append(e.activityClass()).append('\n')
        }
        return sb.toString()
    }

    /** Replaces CR/LF with spaces so a label cannot break the line format. */
    @JvmStatic
    fun sanitiseLine(s: String?): String =
        s?.replace('\r', ' ')?.replace('\n', ' ') ?: ""

    @JvmStatic
    fun from(a: AppInfo?): Entry? {
        if (a == null) return null
        // TV inputs are cached too, so their shelf slot exists on the first frame.
        val cls = if (a.tvInputId != null) TVINPUT_CLASS_PLACEHOLDER else a.component?.className
        return object : Entry {
            override fun pkg(): String = a.packageName
            override fun label(): String = a.label
            override fun activityClass(): String? = cls
        }
    }

    /** Synchronous; safe to call from onCreate. Deletes a corrupt cache. */
    @JvmStatic
    fun readFile(ctx: Context?, visitor: Visitor?): Boolean {
        if (ctx == null || visitor == null) return false
        val dir = ctx.filesDir ?: return false
        val f = File(dir, FILE_NAME)
        if (!f.exists() || f.length() == 0L) return false
        val contents = try {
            String(Files.readAllBytes(f.toPath()), Charsets.UTF_8)
        } catch (ignored: IOException) {
            return false
        } catch (ignored: OutOfMemoryError) {
            return false
        }
        val ok = parse(contents, visitor)
        if (!ok) f.delete()
        return ok
    }

    /** Atomic publish via rename. Call from a background thread. */
    @JvmStatic
    fun writeFile(ctx: Context?, entries: Iterable<Entry?>?) {
        if (ctx == null) return
        val dir = ctx.filesDir ?: return
        val text = serialize(entries)
        if (text.isEmpty()) {
            File(dir, FILE_NAME).delete()
            return
        }
        val tmp = File(dir, TMP_NAME)
        try {
            FileOutputStream(tmp).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
        } catch (ignored: IOException) {
            tmp.delete()
            return
        }
        if (!tmp.renameTo(File(dir, FILE_NAME))) tmp.delete()
    }

    @JvmStatic
    fun writeFileFromAppInfo(ctx: Context?, apps: List<AppInfo?>?) {
        writeFile(ctx, apps?.mapNotNull { from(it) })
    }

    /** ResolveInfo stays null; icon loading falls back to PackageManager. */
    @JvmStatic
    fun toAppInfo(pkg: String, label: String, activityClass: String): AppInfo {
        if (pkg.startsWith(TVINPUT_PKG_PREFIX)) {
            return AppInfo.tvInput(pkg.substring(TVINPUT_PKG_PREFIX.length), label)
        }
        return AppInfo(pkg, label, ComponentName(pkg, activityClass), null)
    }

    @JvmStatic
    fun delete(ctx: Context?) {
        val dir = ctx?.filesDir ?: return
        File(dir, FILE_NAME).delete()
        File(dir, TMP_NAME).delete()
    }
}
