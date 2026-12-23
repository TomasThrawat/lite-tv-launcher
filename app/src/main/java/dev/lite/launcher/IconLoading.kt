@file:JvmName("IconLoading")

package dev.lite.launcher

import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import java.util.ArrayList
import java.util.concurrent.RejectedExecutionException

internal fun LauncherActivity.preWarmIcon(app: AppInfo) {
    val key = app.packageName
    if (iconCache.get(key) != null || iconInflight.containsKey(key)) return

    // Register an empty waiter list — visible cells self-register via loadIconAsync/bind().
    // The redundant attached-cell scan was removed: it caused double setIconBitmap delivery
    // when a cell was already in the waiters list AND matched the attached scan.
    val waiters: MutableList<IconTarget> = ArrayList(2)
    iconInflight.put(key, waiters)
    try {
        iconExecutor.execute {
            if (destroyed) return@execute
            var bmp: Bitmap? = null
            try {
                // Disk-first, then PM. See loadIconBlocking for the full pipeline.
                bmp = loadIconBlocking(app)
                if (bmp != null) iconCache.put(key, bmp)
            } catch (_: OutOfMemoryError) {
            } catch (_: RuntimeException) {
            }
            if (destroyed) return@execute
            val fb = bmp
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                val pending = iconInflight.remove(key)
                if (pending != null && fb != null) {
                    for (i in 0 until pending.size) {
                        val cell = pending[i]
                        if (cell.iconTargetVisible() && key == cell.iconTargetPackage()) {
                            cell.setIconBitmap(fb)
                        }
                    }
                }
                if (fb != null) onIconLoaded(key, fb)
            }
        }
    } catch (_: RejectedExecutionException) {
        iconInflight.remove(key)
    }
}

internal fun LauncherActivity.loadIconBlocking(app: AppInfo?): Bitmap? {
    if (app == null) return null
    val dc = iconDiskCache
    val iconPx = dp(LauncherActivity.ICON_DP)
    if (dc != null) {
        val fromDisk = dc.tryRead(app.packageName, iconPx)
        if (fromDisk != null) return fromDisk
    }
    val d = resolveIconDrawable(app)
    val fresh = if (d != null) IconRenderer.process(d, iconPx) else null
    if (fresh != null && dc != null) dc.writeAsync(app.packageName, iconPx, fresh)
    return fresh
}

internal fun LauncherActivity.resolveIconDrawable(app: AppInfo?): Drawable? {
    if (app == null) return null
    val deviceDensityDpi = Math.round(density * DisplayMetrics.DENSITY_DEFAULT)
    val targetDensity = Math.min(deviceDensityDpi * 2, DisplayMetrics.DENSITY_XXXHIGH)
    val ri = app.ri
    if (ri != null) {
        val ai: ActivityInfo? = ri.activityInfo
        if (ai != null) {
            val iconRes = ai.getIconResource()
            if (iconRes != 0) {
                try {
                    val res: Resources = pm.getResourcesForApplication(ai.packageName)
                    val d = res.getDrawableForDensity(iconRes, targetDensity, null)
                    if (d != null) return d
                } catch (_: Exception) {
                }
            }
        }
        try {
            return ri.loadIcon(pm)
        } catch (_: RuntimeException) {
            return null
        }
    }
    if (app.component != null) {
        try {
            return pm.getActivityIcon(app.component)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        } catch (_: RuntimeException) {
            return null
        }
    }
    return null
}

internal fun LauncherActivity.resolveBannerDrawable(app: AppInfo?): Drawable? {
    if (app == null) return null
    try {
        val info = app.ri?.activityInfo
        if (info != null) {
            val b = info.loadBanner(pm)
            if (b != null) return b
        }
    } catch (_: RuntimeException) {
    }
    try {
        val b = pm.getApplicationBanner(app.packageName)
        if (b != null) return b
    } catch (_: PackageManager.NameNotFoundException) {
    } catch (_: RuntimeException) {
    }
    return null
}

internal fun LauncherActivity.loadBannerBlocking(app: AppInfo?): Bitmap? {
    if (app == null) return null
    val w = tileWpx
    val h = bannerHpx
    val corner = tileCornerPx
    if (app.tvInputId != null) {
        return IconRenderer.generateInputTile(w, h, corner, app.label, density)
    }
    val banner = resolveBannerDrawable(app)
    if (banner != null) {
        val b = IconRenderer.processBannerArt(banner, w, h, corner)
        if (b != null) return b
    }
    val icon = resolveIconDrawable(app)
    return IconRenderer.generateBannerTile(icon, w, h, corner)
}

internal fun LauncherActivity.preWarmBanner(app: AppInfo) {
    if (bannerCache == null) return
    val key = app.packageName
    if (bannerCache.get(key) != null || bannerInflight.containsKey(key)) return
    val waiters: MutableList<IconTarget> = ArrayList(2)
    bannerInflight.put(key, waiters)
    try {
        iconExecutor.execute {
            if (destroyed) return@execute
            var bmp: Bitmap? = null
            try {
                bmp = loadBannerBlocking(app)
                if (bmp != null) bannerCache.put(key, bmp)
            } catch (_: OutOfMemoryError) {
            } catch (_: RuntimeException) {
            }
            if (destroyed) return@execute
            val fb = bmp
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                val pending = bannerInflight.remove(key)
                if (pending != null && fb != null) {
                    for (i in 0 until pending.size) {
                        val cell = pending[i]
                        if (cell.iconTargetVisible() && key == cell.iconTargetPackage()) {
                            cell.setIconBitmap(fb)
                        }
                    }
                }
            }
        }
    } catch (_: RejectedExecutionException) {
        bannerInflight.remove(key)
    }
}

internal fun LauncherActivity.loadBannerAsync(app: AppInfo, target: IconTarget) {
    if (bannerCache == null) return
    val key = app.packageName
    val cached = bannerCache.get(key)
    if (cached != null) {
        target.setIconBitmap(cached)
        return
    }
    var waiters = bannerInflight.get(key)
    if (waiters != null) {
        if (!waiters.contains(target)) waiters.add(target)
        return
    }
    waiters = ArrayList(2)
    waiters.add(target)
    bannerInflight.put(key, waiters)
    val fw = waiters
    try {
        iconExecutor.execute {
            if (destroyed) return@execute
            var bmp: Bitmap? = null
            try {
                bmp = loadBannerBlocking(app)
                if (bmp != null) bannerCache.put(key, bmp)
            } catch (_: OutOfMemoryError) {
            } catch (_: RuntimeException) {
            }
            if (destroyed) return@execute
            val fb = bmp
            runOnUiThread {
                if (destroyed) return@runOnUiThread
                bannerInflight.remove(key)
                if (fb == null) return@runOnUiThread
                for (cell in fw) {
                    if (cell.iconTargetVisible() && key == cell.iconTargetPackage()) {
                        cell.setIconBitmap(fb)
                    }
                }
            }
        }
    } catch (_: RejectedExecutionException) {
        bannerInflight.remove(key)
    }
}
