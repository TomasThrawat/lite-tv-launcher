package dev.lite.launcher

/**
 * Parse / serialize helpers for the persisted remote-key map ("kc=pkg,kc=pkg")
 * and hidden-apps set ("pkg,pkg"). Android-free so JVM tests can run it.
 */
internal object KeymapStore {

    fun interface KeymapVisitor {
        fun put(keycode: Int, pkg: String)
    }

    fun interface Consumer<T> {
        fun accept(value: T)
    }

    /**
     * Forwards every accepted entry to [visitor].
     * Returns true if anything was dropped, so the caller should re-save.
     */
    @JvmStatic
    fun parseKeyMap(raw: String?, curatedKeycodes: IntArray?, visitor: KeymapVisitor): Boolean {
        if (raw.isNullOrEmpty()) return false
        var dropped = false
        var start = 0
        while (start < raw.length) {
            val comma = raw.indexOf(',', start)
            val end = if (comma < 0) raw.length else comma
            val eq = raw.indexOf('=', start)
            if (eq > start && eq < end - 1) {
                val keycode = raw.substring(start, eq).toIntOrNull()
                if (keycode != null && isCurated(keycode, curatedKeycodes)) {
                    visitor.put(keycode, raw.substring(eq + 1, end))
                } else {
                    dropped = true
                }
            } else if (end > start) {
                dropped = true
            }
            start = end + 1
        }
        return dropped
    }

    /** Parallel arrays to "kc=pkg,kc=pkg"; null or empty packages are skipped. */
    @JvmStatic
    fun serializeKeyMap(keycodes: IntArray?, packages: Array<String?>?): String {
        if (keycodes == null || packages == null) return ""
        require(keycodes.size == packages.size) {
            "keycodes/packages length mismatch: ${keycodes.size} vs ${packages.size}"
        }
        val sb = StringBuilder(keycodes.size * 12)
        for (i in keycodes.indices) {
            val pkg = packages[i]
            if (pkg.isNullOrEmpty()) continue
            if (sb.isNotEmpty()) sb.append(',')
            sb.append(keycodes[i]).append('=').append(pkg)
        }
        return sb.toString()
    }

    @JvmStatic
    fun parseHiddenApps(raw: String?, sink: Consumer<String>) {
        if (raw.isNullOrEmpty()) return
        var start = 0
        while (start < raw.length) {
            val comma = raw.indexOf(',', start)
            val end = if (comma < 0) raw.length else comma
            if (end > start) sink.accept(raw.substring(start, end))
            start = end + 1
        }
    }

    @JvmStatic
    fun serializeHiddenApps(packages: Iterable<String?>?): String {
        if (packages == null) return ""
        val sb = StringBuilder(64)
        for (p in packages) {
            if (p.isNullOrEmpty()) continue
            if (sb.isNotEmpty()) sb.append(',')
            sb.append(p)
        }
        return sb.toString()
    }

    @JvmStatic
    fun isCurated(kc: Int, curatedKeycodes: IntArray?): Boolean =
        curatedKeycodes != null && kc in curatedKeycodes
}
