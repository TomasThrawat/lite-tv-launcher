@file:JvmName("WindowChrome")

package com.launcher

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.util.Log
import android.widget.ImageView
import java.io.File
import kotlin.concurrent.thread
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
        importVideo(uri)
        return
    }
    prefs.edit().remove(LauncherActivity.KEY_WP_VIDEO).apply()
    File(filesDir, VIDEO_POSTER).delete()
    showVideoWallpaper()
    wallpaperCtl?.let {
        it.resetUserLoadingGuard()
        it.applyFromUri(uri)
    }
}

internal fun LauncherActivity.showVideoWallpaper() {
    videoHost.removeAllViews()
    videoHost.tag = null
    videoHost.setBackgroundColor(Color.TRANSPARENT)
    val saved = prefs.getString(LauncherActivity.KEY_WP_VIDEO, null) ?: return
    val uri = Uri.parse(saved)
    // Hides the still wallpaper, so it never flashes while the player starts.
    videoHost.setBackgroundColor(Color.BLACK)

    // The first frame of the video stays underneath until playback draws over it.
    val poster = ImageView(this)
    poster.scaleType = ImageView.ScaleType.CENTER_CROP
    BitmapFactory.decodeFile(File(filesDir, VIDEO_POSTER).path)?.let { poster.setImageBitmap(it) }
    videoHost.addView(poster, LauncherActivity.MATCH, LauncherActivity.MATCH)

    // A video saved by an older version is copied into the app once, then played.
    if (uri.scheme == "content") importVideo(uri) else playVideo(uri, newVideoToken(), 1)
}

private fun LauncherActivity.newVideoToken(): Any = Any().also { videoHost.tag = it }

/** Adds a fresh player view. A failed one is replaced, because its surface may be unusable. */
private fun LauncherActivity.playVideo(uri: Uri, token: Any, attempt: Int, software: Boolean = false) {
    if (destroyed || videoHost.tag !== token) return
    var view: VideoWallpaperView? = null
    view = VideoWallpaperView(this, uri, software) { code, playedWell ->
        videoHost.removeView(view)
        // Right after a reboot the video decoder can stay busy for a while: about 2 minutes in total.
        // A player that ran fine before stopping starts a new series of retries.
        val tries = if (playedWell) 1 else attempt
        if (!software) showToast("Video: software decoder ($code)")
        if (tries < 15) {
            videoHost.postDelayed({ playVideo(uri, token, tries + 1, software = true) }, tries * 1000L)
        } else {
            showToast(getString(R.string.toast_wallpaper_load_failed) + " ($code)")
        }
    }
    videoHost.addView(view, LauncherActivity.MATCH, LauncherActivity.MATCH)
}

/** Copies the video into private storage, so USB drives and permissions no longer matter. */
private fun LauncherActivity.importVideo(source: Uri) {
    thread {
        val target = File(filesDir, VIDEO_FILE)
        val temp = File(filesDir, "$VIDEO_FILE.tmp")
        val copied = runCatching {
            contentResolver.openInputStream(source)!!.use { input ->
                temp.outputStream().use { input.copyTo(it) }
            }
            // Read the first frame before any player exists, so they never compete for a decoder.
            writePoster(temp, File(filesDir, VIDEO_POSTER))
            check(temp.renameTo(target))
        }.onFailure { Log.w("VideoWallpaper", "Could not copy the video", it) }.isSuccess
        runOnUiThread {
            if (destroyed) return@runOnUiThread
            if (copied) {
                prefs.edit().putString(LauncherActivity.KEY_WP_VIDEO, Uri.fromFile(target).toString()).apply()
                showVideoWallpaper()
            } else if (prefs.getString(LauncherActivity.KEY_WP_VIDEO, null) == source.toString()) {
                playVideo(source, newVideoToken(), 1)
            } else {
                showToast(getString(R.string.toast_wallpaper_load_failed))
            }
        }
    }
}

private fun writePoster(video: File, poster: File) {
    poster.delete()
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(video.path)
        val frame = retriever.getFrameAtTime(0) ?: return
        poster.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    } catch (e: Exception) {
        Log.w("VideoWallpaper", "Could not read the first frame", e)
    } finally {
        runCatching { retriever.release() }
    }
}

private const val VIDEO_FILE = "wallpaper.mp4"
private const val VIDEO_POSTER = "video_poster.jpg"
