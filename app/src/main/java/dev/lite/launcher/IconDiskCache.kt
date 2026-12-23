package dev.lite.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Per-package disk cache for processed icons, stored as {pkg}-{px}.icn so a
 * DPI change naturally misses. Writes and deletes run on one background thread
 * (tmp + rename); reads are synchronous and belong on an icon worker thread.
 */
internal class IconDiskCache(appContext: Context) {

    private val dir = File(appContext.filesDir, DIR_NAME)

    @Volatile
    private var shuttingDown = false

    private val writeExecutor = ThreadPoolExecutor(
        1, 1, 30L, TimeUnit.SECONDS,
        ArrayBlockingQueue(QUEUE_CAP),
        ThreadPoolExecutor.DiscardOldestPolicy()
    )

    init {
        if (!dir.exists()) dir.mkdirs()
        writeExecutor.allowCoreThreadTimeOut(true)
        // Queued first, so later writes can never be swept away.
        try {
            writeExecutor.execute { purgeOrphans() }
        } catch (ignored: RejectedExecutionException) {
        }
    }

    /** Null on a miss or decode failure. Never call on the UI thread. */
    fun tryRead(pkg: String?, iconPx: Int): Bitmap? {
        if (pkg.isNullOrEmpty() || iconPx <= 0 || shuttingDown) return null
        val f = fileFor(pkg, iconPx)
        if (!f.exists() || f.length() == 0L) return null
        return try {
            FileInputStream(f).use { input ->
                // Not HARDWARE: icon pixels must stay readable.
                val opts = BitmapFactory.Options()
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888
                BitmapFactory.decodeStream(input, null, opts)
            }
        } catch (ignored: IOException) {
            f.delete()
            null
        } catch (ignored: OutOfMemoryError) {
            f.delete()
            null
        }
    }

    /** Fire and forget; the oldest queued write is dropped under pressure. */
    fun writeAsync(pkg: String?, iconPx: Int, bmp: Bitmap?) {
        if (pkg.isNullOrEmpty() || iconPx <= 0 || shuttingDown) return
        if (bmp == null || bmp.isRecycled) return
        if (bmp.config == Bitmap.Config.HARDWARE) return
        try {
            writeExecutor.execute { writeSync(pkg, iconPx, bmp) }
        } catch (ignored: RejectedExecutionException) {
        }
    }

    private fun writeSync(pkg: String, iconPx: Int, bmp: Bitmap) {
        if (shuttingDown || bmp.isRecycled) return
        val tmp = File(dir, "$pkg-$iconPx$TMP_EXT")
        if (!dir.exists()) dir.mkdirs()
        val wrote = try {
            FileOutputStream(tmp).buffered().use { out ->
                // Legacy WEBP is the only choice on minSdk 26.
                @Suppress("DEPRECATION")
                val format = Bitmap.CompressFormat.WEBP
                bmp.compress(format, QUALITY, out)
            }
        } catch (ignored: IOException) {
            false
        } catch (ignored: OutOfMemoryError) {
            false
        }
        if (!wrote || !tmp.renameTo(fileFor(pkg, iconPx))) tmp.delete()
    }

    /** Removes every cached resolution for [pkg] on the write thread. */
    fun delete(pkg: String?) {
        if (pkg.isNullOrEmpty() || shuttingDown) return
        try {
            writeExecutor.execute {
                val prefix = "$pkg-"
                dir.listFiles()?.forEach { f ->
                    val n = f.name
                    if (n.startsWith(prefix) && (n.endsWith(EXT) || n.endsWith(TMP_EXT))) {
                        f.delete()
                    }
                }
            }
        } catch (ignored: RejectedExecutionException) {
        }
    }

    fun shutdown() {
        beginShutdown()
        awaitShutdown(300)
    }

    /** Phase 1: stop accepting work. Idempotent. */
    fun beginShutdown() {
        shuttingDown = true
        try {
            writeExecutor.shutdown()
        } catch (ignored: Throwable) {
        }
    }

    /** Phase 2: bounded wait, then force. */
    fun awaitShutdown(timeoutMs: Long) {
        try {
            if (timeoutMs > 0) writeExecutor.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            try {
                writeExecutor.shutdownNow()
            } catch (ignored: Throwable) {
            }
        }
    }

    private fun fileFor(pkg: String, iconPx: Int) = File(dir, "$pkg-$iconPx$EXT")

    /** Deletes files left by the old {pkg}.cache naming. */
    private fun purgeOrphans() {
        if (shuttingDown) return
        dir.listFiles()?.forEach { f ->
            val n = f.name
            if (n.endsWith(LEGACY_EXT) || n.endsWith(LEGACY_TMP_EXT)) f.delete()
        }
    }

    private companion object {
        const val DIR_NAME = "icons"
        const val EXT = ".icn"
        const val TMP_EXT = ".icn.tmp"
        const val LEGACY_EXT = ".cache"
        const val LEGACY_TMP_EXT = ".cache.tmp"
        const val QUALITY = 95
        const val QUEUE_CAP = 64
    }
}
