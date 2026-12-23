package dev.lite.launcher

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.io.PrintWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Tiny crash sink: appends uncaught stack traces to filesDir/crash.log (rotated
 * past 32 KB), logs them, then delegates to the previous handler.
 */
internal object CrashLogger {

    private const val TAG = "Lite TV Launcher"
    private const val FILE_NAME = "crash.log"
    private const val MAX_BYTES = 32L * 1024L

    private val TS_FMT: DateTimeFormatter = DateTimeFormatter
        .ofPattern("yyyy-MM-dd HH:mm:ss.SSS'Z'")
        .withZone(ZoneId.of("UTC"))

    /** Idempotent: does nothing if our handler is already installed. */
    @JvmStatic
    fun install(appContext: Context) {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        if (prev is LiteTvLauncherHandler) return
        Thread.setDefaultUncaughtExceptionHandler(
            LiteTvLauncherHandler(appContext.applicationContext, prev)
        )
    }

    private class LiteTvLauncherHandler(
        private val ctx: Context,
        private val next: Thread.UncaughtExceptionHandler?
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            try {
                Log.e(TAG, "Uncaught on thread " + t.name, e)
                append(ctx, t, e)
            } catch (ignored: Throwable) {
                // Logging a crash must never itself crash.
            }
            if (next != null) next.uncaughtException(t, e) else Runtime.getRuntime().exit(2)
        }
    }

    private fun append(ctx: Context, t: Thread, e: Throwable) {
        val dir: File = ctx.filesDir ?: return
        val f = File(dir, FILE_NAME)
        try {
            if (f.exists() && f.length() > MAX_BYTES) {
                val bak = File(dir, "$FILE_NAME.0")
                // Best-effort delete then rename.
                if (bak.exists()) bak.delete()
                f.renameTo(bak)
            }
            PrintWriter(FileWriter(f, true)).use { pw ->
                pw.println("ââââââââââââââââââââââââââââââââââââââââââ")
                pw.println("time:    " + TS_FMT.format(Instant.now()))
                pw.println("thread:  " + t.name)
                pw.println("trace:")
                e.printStackTrace(pw)
                pw.flush()
            }
        } catch (ignored: IOException) {
            // Already logged to logcat.
        } catch (ignored: SecurityException) {
            // Already logged to logcat.
        }
    }
}
