@file:JvmName("HomeState")

package com.launcher

import android.content.Intent
import android.graphics.RenderEffect
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View

// App order, the home/drawer boundary, drawer transitions and per-app actions.

internal fun LauncherActivity.applyStoredOrder(apps: MutableList<AppInfo>) {
    val rank = AppOrder.parse(prefs.getString(LauncherActivity.KEY_APP_ORDER, null))
    if (rank.isEmpty()) return
    apps.sortWith { a, b ->
        val ra = rank[a.packageName]
        val rb = rank[b.packageName]
        when {
            ra != null && rb != null -> ra - rb
            ra != null -> -1
            rb != null -> 1
            // Locale-independent, so the order is the same in every locale.
            else -> java.lang.String.CASE_INSENSITIVE_ORDER.compare(a.label, b.label)
        }
    }
}

internal fun LauncherActivity.saveOrder() {
    if (appList.isEmpty()) return
    val pkgs = ArrayList<String>(appList.size)
    for (app in appList) pkgs.add(app.packageName)
    prefs.edit().putString(LauncherActivity.KEY_APP_ORDER, AppOrder.serialize(pkgs)).apply()
    // Mirror the order into the cache so the next cold start does not flicker.
    val snapshot = ArrayList(appList)
    val appCtx = applicationContext
    appExecutor.execute { AppListCache.writeFileFromAppInfo(appCtx, snapshot) }
}

internal fun LauncherActivity.saveHomeCount() {
    prefs.edit().putInt(LauncherActivity.KEY_HOME_COUNT, maxOf(0, homeCount)).apply()
}

/** No-op while the list is empty so an empty home row never gets persisted. */
internal fun LauncherActivity.resolveHomeCount(visibleCount: Int) {
    if (visibleCount <= 0) return
    if (homeCount < 0) {
        val stored = prefs.getInt(LauncherActivity.KEY_HOME_COUNT, -1)
        homeCount = if (stored < 0) {
            HomeDrawerModel.defaultHomeCount(visibleCount)
        } else {
            HomeDrawerModel.clampHomeCount(stored, visibleCount)
        }
        if (homeCount < 1) homeCount = 1
        saveHomeCount()
    } else {
        val clamped = maxOf(1, HomeDrawerModel.clampHomeCount(homeCount, visibleCount))
        if (clamped != homeCount) {
            homeCount = clamped
            saveHomeCount()
        }
    }
}

/** [appList] minus hidden apps. The result is read-only and short-lived. */
internal fun LauncherActivity.buildVisibleList(): List<AppInfo> {
    if (hiddenApps.isEmpty()) return appList
    val visible = visibleScratch
    visible.clear()
    visible.ensureCapacity(appList.size)
    for (app in appList) if (!hiddenApps.contains(app.packageName)) visible.add(app)
    return visible
}

internal fun LauncherActivity.effectiveHomeCount(visibleCount: Int): Int {
    if (visibleCount <= 0) return 0
    return maxOf(1, HomeDrawerModel.clampHomeCount(homeCount, visibleCount))
}

internal fun LauncherActivity.pushHomeRow(row: RecyclingShelfView?, visible: List<AppInfo>, hc: Int) {
    row?.setApps(if (hc >= visible.size) visible else visible.subList(0, hc))
}

/** Writes a reordered visible list back, keeping hidden apps in their slots. */
internal fun LauncherActivity.rebuildAppListFromVisible(newVisible: List<AppInfo>) {
    if (hiddenApps.isEmpty()) {
        if (newVisible !== appList) {
            appList.clear()
            appList.addAll(newVisible)
        }
    } else {
        var next = 0
        val result = appList.map { app ->
            if (hiddenApps.contains(app.packageName) || next >= newVisible.size) app
            else newVisible[next++]
        }
        appList.clear()
        appList.addAll(result)
    }
    appByPackage.clear()
    for (app in appList) appByPackage.put(app.packageName, app)
}

internal fun LauncherActivity.openDrawer() {
    val d = drawer ?: return
    val s = shelf ?: return
    if (d.visibility == View.VISIBLE) return
    val visible = buildVisibleList()
    if (visible.isEmpty()) return
    resetHomeAlpha()
    resolveHomeCount(visible.size)
    val hc = effectiveHomeCount(visible.size)
    d.setApps(visible, hc)
    // Focus lands one row below the favourite the user was on.
    val homeIdx = minOf(maxOf(0, s.focusedIndex), maxOf(0, hc - 1))
    val focus = HomeDrawerModel.navDown(homeIdx, visible.size, hc)
    s.visibility = View.INVISIBLE
    setHomeChromeVisible(false)
    applyDrawerBlur(true)
    d.open(focus)
}

internal fun LauncherActivity.closeDrawer() {
    val d = drawer
    pendingDrawerRefocus = -1
    pendingUninstallPkg = null
    if (d == null || d.visibility != View.VISIBLE || d.closing) return
    val drawerFocus = d.focusedIndex
    if (d.reorderMode) d.exitReorderMode(false)
    // Unblur before the fade to avoid a second blurred flash.
    applyDrawerBlur(false)
    d.close(null)

    // Restore the home surface at once, cross-fading under the closing drawer.
    val s = shelf ?: return
    if (destroyed) return
    val visible = ArrayList(buildVisibleList())
    resolveHomeCount(visible.size)
    val hc = effectiveHomeCount(visible.size)
    setHomeChromeVisible(true)
    s.visibility = View.VISIBLE
    if (hc <= 0 || visible.isEmpty()) {
        pushHomeRow(s, visible, hc)
        ringView?.visibility = View.INVISIBLE
        netBtn?.requestFocus()
        return
    }
    s.focusedIndex = if (drawerFocus in 0 until hc) drawerFocus else maxOf(0, hc - 1)
    s.snapNextFocus = true
    beginHomeFadeIn()
    pushHomeRow(s, visible, hc)
}

/** Fades without a hardware layer, which would clip the scaled focused tile. */
private fun LauncherActivity.beginHomeFadeIn() {
    fadeViewIn(shelf)
    fadeViewIn(clockView)
    fadeViewIn(weatherView)
    fadeViewIn(ringView)
    fadeViewIn(netBtn, 0.6f)
    fadeViewIn(mapperBtnView, 0.6f)
}

private fun fadeViewIn(view: View?, to: Float = 1f) {
    if (view == null) return
    view.animate().cancel()
    view.alpha = 0f
    view.animate()
        .alpha(to)
        .setDuration(LauncherActivity.DRAWER_ANIM_MS.toLong())
        .setInterpolator(LauncherActivity.SCROLL_EASE)
        .start()
}

private fun restoreAlpha(view: View?, alpha: Float) {
    if (view == null) return
    view.animate().cancel()
    view.alpha = alpha
}

internal fun LauncherActivity.resetHomeAlpha() {
    restoreAlpha(shelf, 1f)
    restoreAlpha(clockView, 1f)
    restoreAlpha(weatherView, 1f)
    restoreAlpha(ringView, 1f)
    restoreAlpha(netBtn, 0.6f)
    restoreAlpha(mapperBtnView, 0.6f)
}

internal fun LauncherActivity.applyDrawerBlur(on: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val effect = if (on) {
        val radius = dp(36).toFloat()
        RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP)
    } else {
        null
    }
    wallpaperFront?.setRenderEffect(effect)
    wallpaperBack?.setRenderEffect(effect)
}

internal fun LauncherActivity.setHomeChromeVisible(visible: Boolean) {
    val state = if (visible) View.VISIBLE else View.INVISIBLE
    netBtn?.visibility = state
    mapperBtnView?.visibility = state
    clockView?.visibility = state
    weatherView.visibility = state
}

internal fun LauncherActivity.doUninstall(app: AppInfo?): Boolean {
    if (app == null || app.tvInputId != null) return false
    val uri = Uri.fromParts("package", app.packageName, null)
    val primary = Intent(Intent.ACTION_DELETE, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (tryStartActivityResolved(primary)) return true
    @Suppress("DEPRECATION")
    val fallback = Intent(Intent.ACTION_UNINSTALL_PACKAGE, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (tryStartActivityResolved(fallback)) return true
    showToast(getString(R.string.toast_cannot_uninstall, app.label))
    return false
}

internal fun LauncherActivity.doAppInfo(app: AppInfo?): Boolean {
    if (app == null || app.tvInputId != null) return false
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", app.packageName, null)
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (tryStartActivityResolved(intent)) return true
    showToast(getString(R.string.toast_no_app_info))
    return false
}

/** Hides [app] from the shelf and drawer and keeps D-pad focus on a valid cell. */
internal fun LauncherActivity.hideApp(app: AppInfo?, fromDrawer: Boolean, focusHint: Int) {
    if (app == null) return
    // Read before mutating the hidden set.
    val wasHome = focusHint >= 0 && focusHint < effectiveHomeCount(countVisible(appList))
    if (!hiddenApps.add(app.packageName)) return
    saveHiddenApps()
    if (wasHome && homeCount > 1) {
        homeCount--
        saveHomeCount()
    }
    keymapHideBuiltSize = -1
    keymapHideDirty = true
    val s = shelf ?: return
    applyShelfApps(s)
    val d = drawer
    if (fromDrawer && d != null && d.visibility == View.VISIBLE) {
        // Posted after setApps' own focus request, so this one wins.
        d.post {
            if (d.visibility != View.VISIBLE) return@post
            val n = countVisible(appList)
            if (n > 0) d.requestFocusOnIndex(focusHint.coerceIn(0, n - 1), true)
        }
    } else {
        val last = s.lastIndex()
        if (last < 0) netBtn?.requestFocus()
        else s.requestFocusOnIndex(focusHint.coerceIn(0, last), true)
    }
}

/** Some stripped TV ROMs have no Settings or uninstaller activity. */
private fun LauncherActivity.tryStartActivityResolved(intent: Intent): Boolean =
    try {
        if (intent.resolveActivity(pm) == null) {
            false
        } else {
            startActivity(intent)
            true
        }
    } catch (ignored: Exception) {
        false
    }
