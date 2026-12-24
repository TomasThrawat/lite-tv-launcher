@file:JvmName("StartupCaches")

package dev.lite.launcher

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Creates the prefs handle, the icon and banner caches and the background executors. */
internal fun LauncherActivity.initCaches() {
    // Obtained first: this starts the async prefs load in parallel with buildLayout,
    // so the first read blocks the UI thread as little as possible.
    prefs = getSharedPreferences(LauncherActivity.PREFS, Context.MODE_PRIVATE)
    // Some stripped TV firmware has no ActivityService; fall back to a 64 MB heap class.
    val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager?
    val memMb = am?.memoryClass ?: 64
    val cacheMb = minOf(memMb / 8, 16)
    // Must exist before icon tasks run; shut down in onDestroy().
    iconDiskCache = IconDiskCache(this)
    // Memory only: disk reads happen on iconExecutor, never in a UI-thread get().
    iconCache = bitmapCache(cacheMb * 1024 * 1024)
    // Few banner tiles are alive at once, so a third of the icon budget is enough.
    bannerCache = bitmapCache(maxOf(2, cacheMb / 3) * 1024 * 1024)

    val iconWorkers = maxOf(2, Runtime.getRuntime().availableProcessors())
    // The queue must exceed any realistic app count: a silently discarded task would
    // leave its iconInflight entry behind and the icon stuck on the placeholder.
    val icons = ThreadPoolExecutor(
        iconWorkers, iconWorkers, 30L, TimeUnit.SECONDS,
        ArrayBlockingQueue(1024), ThreadPoolExecutor.DiscardOldestPolicy()
    )
    icons.allowCoreThreadTimeOut(true)
    iconExecutor = icons

    // Single thread for the PackageManager scan.
    val apps = ThreadPoolExecutor(
        1, 1, 30L, TimeUnit.SECONDS,
        ArrayBlockingQueue(1), ThreadPoolExecutor.DiscardPolicy()
    )
    apps.allowCoreThreadTimeOut(true)
    appExecutor = apps
}

private fun bitmapCache(maxBytes: Int) = object : LruCache<String, Bitmap>(maxBytes) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}
