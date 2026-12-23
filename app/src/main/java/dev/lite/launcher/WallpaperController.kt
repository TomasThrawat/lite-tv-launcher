package dev.lite.launcher

import android.app.Activity
import android.app.WallpaperManager
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.animation.Interpolator
import android.widget.ImageView
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

/** Loads, caches and cross-fades the home-screen wallpaper. */
internal class WallpaperController(
    private val host: Activity,
    private val prefs: SharedPreferences,
    private val prefKeyUri: String,
    private val front: ImageView?,
    private val back: ImageView?,
    @Volatile private var screenW: Int,
    @Volatile private var screenH: Int,
    private val fadeEase: Interpolator?,
    private val toastFn: ToastFn?
) {
    fun interface ToastFn {
        fun show(msg: String)
    }

    private val executor = ThreadPoolExecutor(
        1, 1, 30L, TimeUnit.SECONDS,
        ArrayBlockingQueue<Runnable>(4),
        ThreadPoolExecutor.DiscardOldestPolicy()
    ).apply { allowCoreThreadTimeOut(true) }

    private val systemLoading = AtomicBoolean(false)
    private val userLoading = AtomicBoolean(false)

    @Volatile private var destroyed = false
    private var snapshotPrePainted = false

    fun onConfigurationChanged(newScreenW: Int, newScreenH: Int) {
        screenW = newScreenW
        screenH = newScreenH
    }

    fun loadSnapshotSync(): Boolean {
        if (front == null || destroyed) return false
        val f = File(host.filesDir, SNAPSHOT_FILE)
        if (!f.exists() || f.length() == 0L) return false
        var bmp: Bitmap? = null
        try {
            val opts = BitmapFactory.Options()
            opts.inPreferredConfig = Bitmap.Config.HARDWARE
            FileInputStream(f).use { bmp = BitmapFactory.decodeStream(it, null, opts) }
        } catch (ignored: IOException) {
            f.delete()
        } catch (ignored: OutOfMemoryError) {
            f.delete()
        }
        val decoded = bmp ?: return false
        front.setImageBitmap(decoded)
        front.alpha = 1f
        snapshotPrePainted = true
        return true
    }

    fun loadStored() {
        if (snapshotPrePainted) return
        val uri = prefs.getString(prefKeyUri, null)
        if (uri != null) applyFromUri(Uri.parse(uri)) else loadSystem()
    }

    fun loadSystem() {
        if (!systemLoading.compareAndSet(false, true)) return
        executor.execute {
            var bmp: Bitmap? = null
            try {
                val d = WallpaperManager.getInstance(host).drawable
                if (d != null) bmp = wpDrawable(d)
            } catch (ignored: Exception) {
            } catch (ignored: OutOfMemoryError) {
            }
            val fb = toHardwareOrSelf(bmp)
            systemLoading.set(false)
            if (!destroyed) host.runOnUiThread { if (fb != null) crossfade(fb) }
        }
    }

    fun applyFromUri(uri: Uri) {
        if (!userLoading.compareAndSet(false, true)) return
        executor.execute {
            var argb: Bitmap? = null
            try {
                val opts = BitmapFactory.Options()
                opts.inJustDecodeBounds = true
                host.contentResolver.openInputStream(uri).use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
                if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                    userLoading.set(false)
                    return@execute
                }
                opts.inSampleSize = computeSampleSizeAtLeast(opts.outWidth, opts.outHeight, screenW, screenH)
                opts.inJustDecodeBounds = false
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888
                host.contentResolver.openInputStream(uri).use {
                    if (it != null) argb = BitmapFactory.decodeStream(it, null, opts)
                }
            } catch (ignored: Exception) {
                argb = null
            } catch (ignored: OutOfMemoryError) {
                argb = null
            }
            val scaled = argb?.let { scaleToScreenCrop(it) }
            if (scaled != null && !destroyed) writeSnapshotBestEffort(scaled)
            val fb = toHardwareOrSelf(scaled)
            userLoading.set(false)
            if (!destroyed) host.runOnUiThread {
                if (fb != null) {
                    crossfade(fb)
                    prefs.edit().putString(prefKeyUri, uri.toString()).apply()
                } else {
                    toastFn?.show(host.getString(R.string.toast_wallpaper_load_failed))
                    loadSystem()
                }
            }
        }
    }

    fun resetUserLoadingGuard() {
        userLoading.set(false)
    }

    fun onDestroy() {
        beginShutdown()
        awaitShutdown(300)
        releaseBitmaps()
    }

    fun beginShutdown() {
        destroyed = true
        try {
            executor.shutdown()
        } catch (ignored: Throwable) {
        }
    }

    fun awaitShutdown(timeoutMs: Long) {
        try {
            if (timeoutMs > 0) executor.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            try {
                executor.shutdownNow()
            } catch (ignored: Throwable) {
            }
        }
    }

    fun releaseBitmaps() {
        recycleImageViewBitmap(front)
        recycleImageViewBitmap(back)
        front?.setImageDrawable(null)
        back?.setImageDrawable(null)
    }

    private fun crossfade(fb: Bitmap) {
        if (destroyed || front == null || back == null) return
        if (front.drawable == null) {
            front.setImageBitmap(fb)
            front.alpha = 1f
            return
        }
        front.animate().cancel()
        back.animate().cancel()
        val oldBmp = (front.drawable as? BitmapDrawable)?.bitmap
            ?.takeIf { !it.isRecycled && it !== fb }
        val backBmp = (back.drawable as? BitmapDrawable)?.bitmap
        if (backBmp != null && !backBmp.isRecycled && backBmp !== fb && backBmp !== oldBmp) {
            // Recycle after the next frame so the render thread is done with it.
            back.postOnAnimation { if (!backBmp.isRecycled) backBmp.recycle() }
        }
        back.setImageBitmap(fb)
        back.alpha = 1f
        front.animate()
            .alpha(0f)
            .setDuration(200)
            .setInterpolator(fadeEase)
            .withEndAction {
                if (destroyed) return@withEndAction
                front.setImageBitmap(fb)
                front.alpha = 1f
                back.setImageDrawable(null)
                back.alpha = 1f
                if (oldBmp != null && !oldBmp.isRecycled) {
                    front.postOnAnimation { if (!oldBmp.isRecycled) oldBmp.recycle() }
                }
            }
            .start()
    }

    private fun wpDrawable(d: Drawable): Bitmap {
        val sw = screenW
        val sh = screenH
        val w = if (d.intrinsicWidth > 0) min(d.intrinsicWidth, sw) else sw
        val h = if (d.intrinsicHeight > 0) min(d.intrinsicHeight, sh) else sh
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, w, h)
        d.draw(Canvas(bmp))
        return bmp
    }

    private fun scaleToScreenCrop(src: Bitmap): Bitmap {
        val sw = screenW
        val sh = screenH
        if (sw <= 0 || sh <= 0) return src
        val bw = src.width
        val bh = src.height
        if (bw <= 0 || bh <= 0) return src
        if (bw == sw && bh == sh) return src
        return try {
            val out = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            val scale = max(sw.toFloat() / bw, sh.toFloat() / bh)
            val m = Matrix()
            m.setScale(scale, scale)
            m.postTranslate((sw - bw * scale) * 0.5f, (sh - bh * scale) * 0.5f)
            Canvas(out).drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG))
            if (!src.isRecycled) src.recycle()
            out
        } catch (e: OutOfMemoryError) {
            src
        } catch (e: RuntimeException) {
            src
        }
    }

    private fun writeSnapshotBestEffort(argb: Bitmap) {
        if (argb.isRecycled || argb.config == Bitmap.Config.HARDWARE) return
        val dir = host.filesDir ?: return
        val tmp = File(dir, SNAPSHOT_TMP)
        val dest = File(dir, SNAPSHOT_FILE)
        var wrote = false
        try {
            BufferedOutputStream(FileOutputStream(tmp)).use {
                wrote = argb.compress(Bitmap.CompressFormat.WEBP, SNAPSHOT_QUALITY, it)
            }
        } catch (ignored: IOException) {
            wrote = false
        } catch (ignored: OutOfMemoryError) {
            wrote = false
        }
        if (!wrote || !tmp.renameTo(dest)) tmp.delete()
    }

    companion object {
        private const val SNAPSHOT_FILE = "wallpaper.snap"
        private const val SNAPSHOT_TMP = "wallpaper.snap.tmp"
        private const val SNAPSHOT_QUALITY = 99

        /** Largest power of two that keeps both sides at least screen-sized. */
        @JvmStatic
        fun computeSampleSizeAtLeast(srcW: Int, srcH: Int, screenW: Int, screenH: Int): Int {
            if (screenW <= 0 || screenH <= 0 || srcW <= 0 || srcH <= 0) return 1
            var ss = 1
            while (srcW / (ss * 2) >= screenW && srcH / (ss * 2) >= screenH && ss < 0x8000) ss *= 2
            return ss
        }

        /** Smallest power of two that fits both sides within the screen. */
        @JvmStatic
        fun computeSampleSize(srcW: Int, srcH: Int, screenW: Int, screenH: Int): Int {
            var ss = 1
            while ((srcH / ss > screenH || srcW / ss > screenW) && ss < 0x8000) ss *= 2
            return ss
        }

        private fun recycleImageViewBitmap(iv: ImageView?) {
            val b = (iv?.drawable as? BitmapDrawable)?.bitmap
            if (b != null && !b.isRecycled) b.recycle()
        }

        private fun toHardwareOrSelf(argb: Bitmap?): Bitmap? {
            if (argb == null || argb.config == Bitmap.Config.HARDWARE) return argb
            try {
                val hw = argb.copy(Bitmap.Config.HARDWARE, false)
                if (hw != null) {
                    argb.recycle()
                    return hw
                }
            } catch (ignored: Throwable) {
            }
            return argb
        }
    }
}
