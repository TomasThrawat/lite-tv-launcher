package dev.lite.launcher

/**
 * Serialize / parse for the settings backup file: a "BLBK<TAB>version" header
 * followed by key<TAB>value lines. Unknown keys are ignored, newer versions are
 * rejected. The wallpaper grant is deliberately not included.
 */
internal object SettingsBackup {

    const val MAGIC = "BLBK"
    const val VERSION = 1

    const val K_APP_ORDER = "app_order"
    const val K_HOME_COUNT = "home_count"
    const val K_KEY_MAP = "key_map"
    const val K_HIDDEN = "hidden_apps"
    const val K_CLOCK_MODE = "clock_mode"

    /** Null strings are written as empty so every key is always present. */
    @JvmStatic
    fun serialize(
        appOrder: String?, homeCount: Int, keyMap: String?,
        hiddenApps: String?, clockMode: Int
    ): String {
        val sb = StringBuilder(256)
        sb.append(MAGIC).append('\t').append(VERSION).append('\n')
        line(sb, K_APP_ORDER, appOrder)
        line(sb, K_HOME_COUNT, homeCount.toString())
        line(sb, K_KEY_MAP, keyMap)
        line(sb, K_HIDDEN, hiddenApps)
        line(sb, K_CLOCK_MODE, clockMode.toString())
        return sb.toString()
    }

    private fun line(sb: StringBuilder, key: String, value: String?) {
        val clean = (value ?: "").replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
        sb.append(key).append('\t').append(clean).append('\n')
    }

    /** Returns null for a missing or unsupported header: apply nothing. */
    @JvmStatic
    fun parse(raw: String?): Parsed? {
        if (raw.isNullOrEmpty()) return null
        val lines = raw.split(Regex("\\r?\\n"))

        val header = lines[0].split("\t")
        if (header.size < 2 || header[0] != MAGIC) return null
        val ver = header[1].trim { it <= ' ' }.toIntOrNull() ?: return null
        if (ver < 1 || ver > VERSION) return null

        val map = HashMap<String, String>()
        for (i in 1 until lines.size) {
            val ln = lines[i]
            val tab = ln.indexOf('\t')
            if (tab <= 0) continue
            map[ln.substring(0, tab)] = ln.substring(tab + 1)
        }
        return Parsed(map)
    }

    /** Typed accessor over the parsed key/value pairs. */
    class Parsed(private val m: Map<String, String>) {
        fun has(key: String): Boolean = m.containsKey(key)

        fun str(key: String): String? = m[key]

        fun intVal(key: String, def: Int): Int =
            m[key]?.trim { it <= ' ' }?.toIntOrNull() ?: def
    }
}
