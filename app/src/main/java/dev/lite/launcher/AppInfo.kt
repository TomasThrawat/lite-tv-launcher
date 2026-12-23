package dev.lite.launcher

import android.content.ComponentName
import android.content.pm.ResolveInfo

/** One launchable app (or TV input) on the home shelf or drawer. */
internal class AppInfo private constructor(
    @JvmField val packageName: String,
    @JvmField val label: String,
    @JvmField val component: ComponentName?,
    r: ResolveInfo?,
    /** Non-null only for a TV input (HDMI, AV, tuner, ...). See [TvInputs]. */
    @JvmField val tvInputId: String?
) {
    /**
     * Null for entries rebuilt from [AppListCache] until the package scan grafts
     * it back. Volatile: written on the UI thread, read on icon worker threads.
     */
    @JvmField @Volatile var ri: ResolveInfo? = r

    /** Memoised ellipsised label; UI thread only. Null means not computed yet. */
    @JvmField var displayLabel: String? = null

    constructor(pkg: String, lbl: String, cmp: ComponentName?, r: ResolveInfo?) :
        this(pkg, lbl, cmp, r, null)

    companion object {
        /**
         * TV-input entry. "tvinput://" + inputId is its stable key everywhere a
         * package name is used; it never collides with a real package.
         */
        @JvmStatic
        fun tvInput(inputId: String, label: String): AppInfo =
            AppInfo("tvinput://$inputId", label, null, null, inputId)
    }
}
