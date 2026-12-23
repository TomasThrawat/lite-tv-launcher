package dev.lite.launcher

/**
 * Helpers for the persisted app-shelf order, stored in SharedPreferences as a
 * comma-separated string of package names. Android-free so JVM tests can run it.
 */
internal object AppOrder {

    /**
     * Stored order string -> package-name to rank map. Null or empty input gives
     * an empty map, empty tokens are skipped, the first duplicate wins.
     */
    @JvmStatic
    fun parse(raw: String?): MutableMap<String, Int> {
        val rank = HashMap<String, Int>()
        if (raw.isNullOrEmpty()) return rank
        var idx = 0
        for (p in raw.split(",")) {
            if (p.isEmpty()) continue
            if (!rank.containsKey(p)) rank[p] = idx++
        }
        return rank
    }

    /** Package list -> stored string. Null and empty entries are skipped. */
    @JvmStatic
    fun serialize(packageNames: List<String?>?): String {
        if (packageNames.isNullOrEmpty()) return ""
        val sb = StringBuilder(packageNames.size * 24)
        var first = true
        for (p in packageNames) {
            if (p.isNullOrEmpty()) continue
            if (!first) sb.append(',')
            sb.append(p)
            first = false
        }
        return sb.toString()
    }
}
