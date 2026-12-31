@file:JvmName("WindowChrome")

package com.launcher

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.graphics.Outline
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.Toast

// System bars, tile sizing, card anchoring, toasts and the wallpaper picker.

@Suppress("DEPRECATION")
internal fun LauncherActivity.hideSystemUI() {
    val w = window
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        w.setDecorFitsSystemWindows(false)
        w.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    } else {
        w.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY)
    }
}

/** Sizes banner tiles so six fit a row. */
internal fun LauncherActivity.computeTileDims() {
    val avail = maxOf(0, screenW - dp(24) * 2)
    val stride = if (avail > 0) avail / 6 else dp(150)
    val fitted = minOf(stride - dp(12) * 2, dp(156))
    val width = maxOf(Math.round(fitted * 0.92f), dp(64))
    tileWpx = width
    bannerHpx = Math.round(width * 3f / 5f) // 5:3
    tileCornerPx = Math.round(bannerHpx * 0.20f)
    cellHpx = bannerHpx + dp(28) // banner + focused label
}

/** Places a modal card just under the gear button, or at the given margins before layout. */
internal fun LauncherActivity.anchorCardUnderGear(card: View, defaultTopMarginPx: Int, defaultRightMarginPx: Int) {
    var top = defaultTopMarginPx
    var right = defaultRightMarginPx
    val gear = mapperBtnView
    val r = root
    if (gear != null && r != null && gear.width > 0) {
        gear.getLocationOnScreen(anchorMbLoc)
        r.getLocationOnScreen(anchorRootLoc)
        val rootWidth = if (r.width > 0) r.width else screenW
        top = anchorMbLoc[1] - anchorRootLoc[1] + gear.height + dp(4)
        right = maxOf(rootWidth - (anchorMbLoc[0] - anchorRootLoc[0] + gear.width), dp(8))
    }
    val lp = card.layoutParams as FrameLayout.LayoutParams
    lp.gravity = Gravity.TOP or Gravity.END
    lp.topMargin = top
    lp.rightMargin = right
    card.layoutParams = lp
}

internal fun clipCircular(v: View) {
    v.outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val d = minOf(view.width, view.height)
            val l = (view.width - d) / 2
            val t = (view.height - d) / 2
            outline.setOval(l, t, l + d, t + d)
        }
    }
    v.clipToOutline = true
}

/** Shows a short toast, replacing any still on screen. */
internal fun LauncherActivity.showToast(msg: String) {
    currentToast?.cancel()
    currentToast = Toast.makeText(this, msg, Toast.LENGTH_SHORT).also { it.show() }
}

@Suppress("DEPRECATION")
internal fun LauncherActivity.openStoragePicker() {
    val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
    i.type = "*/*"
    i.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/mp4"))
    i.addCategory(Intent.CATEGORY_OPENABLE)
    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    try {
        startActivityForResult(i, LauncherActivity.REQ_PICK_WP)
    } catch (e: Exception) {
        showToast(getString(R.string.toast_no_file_picker))
    }
}

internal fun LauncherActivity.handleWallpaperPick(req: Int, res: Int, data: Intent?) {
    if (req != LauncherActivity.REQ_PICK_WP || res != Activity.RESULT_OK) return
    val uri = data?.data ?: return
    try {
        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    } catch (e: SecurityException) {
        showToast(getString(R.string.toast_wallpaper_no_permission))
        return
    }
    if (contentResolver.getType(uri) == "video/mp4") {
        prefs.edit().putString(LauncherActivity.KEY_WP_VIDEO, uri.toString()).apply()
        showVideoWallpaper()
        return
    }
    prefs.edit().remove(LauncherActivity.KEY_WP_VIDEO).apply()
    showVideoWallpaper()
    wallpaperCtl?.let {
        it.resetUserLoadingGuard()
        it.applyFromUri(uri)
    }
}

internal fun LauncherActivity.showVideoWallpaper() {
    videoHost.removeAllViews()
    val saved = prefs.getString(LauncherActivity.KEY_WP_VIDEO, null) ?: return
    val video = VideoWallpaperView(this, Uri.parse(saved)) {
        showToast(getString(R.string.toast_wallpaper_load_failed))
    }
    videoHost.addView(video, LauncherActivity.MATCH, LauncherActivity.MATCH)
}
