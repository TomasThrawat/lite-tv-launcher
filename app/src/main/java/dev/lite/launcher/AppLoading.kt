@file:JvmName("AppLoading")

package dev.lite.launcher

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.ArraySet
import android.util.LruCache
import android.view.View
import android.widget.FrameLayout
import java.util.ArrayList
import java.util.Collections
import java.util.concurrent.RejectedExecutionException

internal fun LauncherActivity.loadApps() {
    if (!appsLoading.compareAndSet(false, true)) return
    if (destroyed) {
        appsLoading.set(false)
        return
    }

    if (appList.isEmpty()) {
        val ok = AppListCache.readFile(this) { pkg, lbl, cls ->
            val a = AppListCache.toAppInfo(pkg, lbl, cls)
            appList.add(a)
            appByPackage.put(pkg, a)
        }
        if (ok && !appList.isEmpty()) {
            val s = shelf
            if (s != null) {
                s.focusedIndex = prefs.getInt(LauncherActivity.KEY_SCROLL_IDX, 0)
                applyShelfApps(s, false)
            }
        } else {
            if (!appList.isEmpty()) {
                appList.clear()
                appByPackage.clear()
            }
        }
    }

    try {
        appExecutor.execute {
            val fresh: MutableList<AppInfo>
            try {
                fresh = queryApps()
                applyStoredOrder(fresh)
            } catch (t: Throwable) {
                appsLoading.set(false)
                return@execute
            }
            if (destroyed) {
                appsLoading.set(false)
                return@execute
            }
            val freshFinal = fresh
            runOnUiThread {
                try {
                    if (destroyed) return@runOnUiThread

                    val freshPkgs = ArraySet<String>(freshFinal.size)
                    for (i in 0 until freshFinal.size) {
                        freshPkgs.add(freshFinal[i].packageName)
                    }

                    val cache = iconCache
                    if (cache != null) {
                        for (old in appList) {
                            if (!freshPkgs.contains(old.packageName)) cache.remove(old.packageName)
                        }
                    }

                    pruneHiddenApps(freshPkgs)
                    pruneKeyMap(freshPkgs)

                    var changed = freshFinal.size != appList.size
                    if (!changed) {
                        for (i in 0 until freshFinal.size) {
                            if (!freshFinal[i].packageName.equals(appList[i].packageName)) {
                                changed = true
                                break
                            }
                        }
                    }

                    if (changed) {
                        pendingIconInvalidations.clear()
                        appList.clear()
                        appList.addAll(freshFinal)
                        appByPackage.clear()
                        for (i in 0 until freshFinal.size) {
                            val a = freshFinal[i]
                            appByPackage.put(a.packageName, a)
                        }

                        if (pendingUninstallPkg != null && !freshPkgs.contains(pendingUninstallPkg)) {
                            if (pendingUninstallWasHome && homeCount > 1) {
                                homeCount--
                                saveHomeCount()
                            }
                            pendingUninstallPkg = null
                        }

                        val s = shelf
                        if (s != null) {
                            if (pendingScrollIdx >= 0 && !freshFinal.isEmpty()) {
                                val visibleCount = countVisible(freshFinal)
                                val hc = effectiveHomeCount(visibleCount)
                                if (hc > 0) {
                                    s.focusedIndex = Math.min(pendingScrollIdx, hc - 1)
                                }
                                pendingScrollIdx = -1
                            } else if (!freshFinal.isEmpty()) {
                                val visibleCount = countVisible(freshFinal)
                                val hc = effectiveHomeCount(visibleCount)
                                if (hc > 0) s.focusedIndex = Math.min(s.focusedIndex, hc - 1)
                            }
                            applyShelfApps(s)
                        }

                        if (pendingDrawerRefocus >= 0) {
                            val h = pendingDrawerRefocus
                            pendingDrawerRefocus = -1
                            val dd = drawer
                            if (dd != null && dd.getVisibility() == View.VISIBLE) {
                                dd.post {
                                    if (dd.getVisibility() != View.VISIBLE) return@post
                                    val n = countVisible(appList)
                                    if (n > 0) dd.requestFocusOnIndex(
                                        Math.max(0, Math.min(h, n - 1)),
                                        true
                                    )
                                }
                            }
                        }

                        rebuildOpenChipStripsAfterReconcile()

                        val snapshot = ArrayList<AppInfo>(freshFinal)
                        val appCtx = applicationContext
                        try {
                            appExecutor.execute {
                                AppListCache.writeFileFromAppInfo(appCtx, snapshot)
                            }
                        } catch (_: RejectedExecutionException) {
                        }
                    } else {
                        for (i in 0 until appList.size) {
                            val old = appList[i]
                            val upgrade = freshFinal[i]
                            if (upgrade != null && upgrade.ri != null) {
                                old.ri = upgrade.ri
                            }
                            if (pendingIconInvalidations.contains(old.packageName)) {
                                val c2 = iconCache
                                if (c2 != null) c2.remove(old.packageName)
                                iconInflight.remove(old.packageName)
                                preWarmIcon(old)

                                val bc = bannerCache
                                if (bc != null) bc.remove(old.packageName)
                                bannerInflight.remove(old.packageName)
                                val sb = shelf
                                if (sb != null) sb.refreshBanner(old.packageName)
                                val db = drawer
                                if (db != null) db.refreshBanner(old.packageName)
                            }
                        }
                        pendingIconInvalidations.clear()
                        if (pendingScrollIdx >= 0) {
                            val s = shelf
                            if (s != null && !appList.isEmpty()) {
                                s.requestFocusOnIndex(Math.min(pendingScrollIdx, s.lastIndex()))
                            }
                            pendingScrollIdx = -1
                        }
                    }
                } finally {
                    appsLoading.set(false)
                }
            }
        }
    } catch (e: RejectedExecutionException) {
        appsLoading.set(false)
        uiHandler.postDelayed(pkgReloadRunnable, 400)
    }
}

internal fun LauncherActivity.countVisible(list: List<AppInfo>?): Int {
    if (list == null || list.isEmpty()) return 0
    if (hiddenApps.isEmpty()) return list.size
    var n = 0
    for (i in 0 until list.size) {
        if (!hiddenApps.contains(list[i].packageName)) n++
    }
    return n
}

internal fun LauncherActivity.rebuildOpenChipStripsAfterReconcile() {
    val ko = keymapOverlay
    if (ko == null || ko.getVisibility() != View.VISIBLE) return
    if (keymapMode == LauncherActivity.KEYMAP_MODE_PICKER) {
        rebuildPickerChips()
        keymapPickerBuiltSize = appList.size
        keymapPickerLastIdx = -1
        val ps = keymapPickerStrip
        if (ps != null) {
            val max = Math.max(0, ps.getChildCount() - 1)
            if (keymapPickerIdx > max) keymapPickerIdx = max
            if (keymapPickerIdx < 0) keymapPickerIdx = 0
        }
        refreshKeymapPicker()
    } else if (keymapMode == LauncherActivity.KEYMAP_MODE_HIDE) {
        buildHideChips()
        keymapHideLastIdx = -1
        val n = hideListApps.size
        keymapHideIdx = if (n > 0) Math.min(Math.max(0, keymapHideIdx), n - 1) else -1
        refreshHideStrip()
    }
}

internal fun LauncherActivity.queryApps(): MutableList<AppInfo> {
    val self = packageName
    val seen = ArraySet<String>()
    val out = ArrayList<AppInfo>()
    val tv = isTelevision()
    val leanback = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
    val regular = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val first = if (tv) leanback else regular
    val second = if (tv) regular else leanback

    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        val f = PackageManager.ResolveInfoFlags.of(0)
        addApps(pm.queryIntentActivities(first, f), self, seen, out)
        addApps(pm.queryIntentActivities(second, f), self, seen, out)
    } else {
        @Suppress("DEPRECATION")
        addApps(pm.queryIntentActivities(first, 0), self, seen, out)
        @Suppress("DEPRECATION")
        addApps(pm.queryIntentActivities(second, 0), self, seen, out)
    }

    out.addAll(TvInputs.enumerate(this))
    Collections.sort(out) { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.label, b.label) }
    return out
}

internal fun LauncherActivity.isTelevision(): Boolean {
    val uiMode = resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    return uiMode == Configuration.UI_MODE_TYPE_TELEVISION
}

internal fun LauncherActivity.addApps(
    list: List<ResolveInfo>?,
    self: String,
    seen: ArraySet<String>,
    out: MutableList<AppInfo>
) {
    if (list == null) return
    for (ri in list) {
        val ai: ActivityInfo? = ri.activityInfo
        if (ai == null || ai.packageName == null || ai.name == null) continue
        if (ai.packageName.equals(self)) continue
        if (!seen.add(ai.packageName)) continue

        val rawLabel: CharSequence? = try {
            ri.loadLabel(pm)
        } catch (_: Throwable) {
            null
        }
        val label = rawLabel?.toString() ?: ai.packageName
        out.add(
            AppInfo(
                ai.packageName,
                label,
                ComponentName(ai.packageName, ai.name),
                ri
            )
        )
    }
}
