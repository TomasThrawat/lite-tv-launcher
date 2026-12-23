@file:JvmName("AppShortcuts")

package dev.lite.launcher

import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle
import android.util.ArraySet
import android.view.View

// App launching, remote-key bindings, the hidden set and the shelf refresh. UI thread only.

/**
 * Launches [app]. TV inputs switch source. Apps use the cached component directly,
 * skipping getLaunchIntentForPackage's two binder calls (slow on stripped TV ROMs).
 * [source] anchors the scale-up animation; null for remote-key shortcuts.
 */
internal fun LauncherActivity.launchApp(app: AppInfo, source: View?) {
    val anim = launchAnimBundle(source)
    if (app.tvInputId != null) {
        if (!TvInputs.launch(this, app.tvInputId, anim)) {
            showToast(getString(R.string.toast_input_unavailable))
        }
        return
    }
    // Same intent shape getLaunchIntentForPackage would return.
    try {
        val fast = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(app.packageName)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(fast, anim)
        return
    } catch (ignored: Exception) {
        // Fall through to the legacy paths.
    }
    try {
        val intent = pm.getLaunchIntentForPackage(app.packageName)
        if (intent != null) {
            intent.component = app.component
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent, anim)
            return
        }
    } catch (ignored: Exception) {
    }
    // Last resort: bare ACTION_MAIN plus component.
    try {
        val bare = Intent(Intent.ACTION_MAIN)
        bare.component = app.component
        bare.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(bare, anim)
    } catch (e: Exception) {
        showToast(getString(R.string.toast_app_unavailable))
    }
}

private fun launchAnimBundle(source: View?): Bundle? {
    if (source == null || !source.isAttachedToWindow || source.width <= 0 || source.height <= 0) return null
    return try {
        ActivityOptions.makeScaleUpAnimation(source, 0, 0, source.width, source.height).toBundle()
    } catch (ignored: Exception) {
        null
    }
}

/** Loads the keymap; rewrites prefs if any stale binding was dropped. */
internal fun LauncherActivity.loadKeyMap() {
    keyMap.clear()
    val raw = prefs.getString(LauncherActivity.KEY_KEYMAP, null)
    val dropped = KeymapStore.parseKeyMap(raw, LauncherActivity.SHORTCUT_KEYCODES) { code, pkg ->
        keyMap.put(code, pkg)
    }
    if (dropped) saveKeyMap()
}

internal fun LauncherActivity.saveKeyMap() {
    val n = keyMap.size()
    val keycodes = IntArray(n) { keyMap.keyAt(it) }
    val packages = Array<String?>(n) { keyMap.valueAt(it) }
    prefs.edit()
        .putString(LauncherActivity.KEY_KEYMAP, KeymapStore.serializeKeyMap(keycodes, packages))
        .apply()
}

internal fun LauncherActivity.loadHiddenApps() {
    hiddenApps.clear()
    val raw = prefs.getString(LauncherActivity.KEY_HIDDEN, null)
    KeymapStore.parseHiddenApps(raw) { hiddenApps.add(it) }
}

internal fun LauncherActivity.saveHiddenApps() {
    prefs.edit()
        .putString(LauncherActivity.KEY_HIDDEN, KeymapStore.serializeHiddenApps(hiddenApps))
        .apply()
}

/** Drops bindings to uninstalled packages so the settings slots read correctly. */
internal fun LauncherActivity.pruneKeyMap(installedPkgs: ArraySet<String>?) {
    if (keyMap.size() == 0 || installedPkgs == null) return
    var changed = false
    for (i in keyMap.size() - 1 downTo 0) {
        val pkg = keyMap.valueAt(i)
        if (pkg == null || !installedPkgs.contains(pkg)) {
            keyMap.removeAt(i)
            changed = true
        }
    }
    if (changed) saveKeyMap()
}

internal fun LauncherActivity.pruneHiddenApps(installedPkgs: ArraySet<String>?) {
    if (hiddenApps.isEmpty() || installedPkgs == null) return
    var changed = false
    for (i in hiddenApps.size - 1 downTo 0) {
        if (!installedPkgs.contains(hiddenApps.valueAt(i))) {
            hiddenApps.removeAt(i)
            changed = true
        }
    }
    if (changed) saveHiddenApps()
}

/**
 * Pushes appList minus hiddenApps to the home row and the drawer.
 * [resolveCount] is false only for the cold-start cache pre-paint: the cache omits
 * TV inputs, so resolving there would shrink and persist homeCount.
 */
internal fun LauncherActivity.applyShelfApps(s: RecyclingShelfView?, resolveCount: Boolean = true) {
    if (s == null) return
    val visible = HomeState.buildVisibleList(this)
    if (resolveCount) {
        HomeState.resolveHomeCount(this, visible.size)
    } else if (homeCount < 0) {
        homeCount = maxOf(1, prefs.getInt(LauncherActivity.KEY_HOME_COUNT, 1))
    }
    val hc = HomeState.effectiveHomeCount(this, visible.size)
    // Clamp first, or a stale index makes focus jump to the last cell.
    if (hc > 0) s.focusedIndex = minOf(s.focusedIndex, hc - 1)
    HomeState.pushHomeRow(this, s, visible, hc)
    drawer?.setApps(visible, hc)
}

/** Warms the keymap overlay's chip icons; cache hits return early. */
internal fun LauncherActivity.preWarmChipIcons() {
    for (i in 0 until appList.size) IconLoading.preWarmIcon(this, appList[i])
}

internal fun LauncherActivity.findAppByPackage(pkg: String): AppInfo? {
    appByPackage[pkg]?.let { return it }
    if (appByPackage.isEmpty() && appList.isNotEmpty()) {
        return appList.firstOrNull { it.packageName == pkg }
    }
    return null
}
