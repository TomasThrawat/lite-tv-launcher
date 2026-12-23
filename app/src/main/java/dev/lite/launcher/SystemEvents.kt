package dev.lite.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.text.format.DateFormat
import android.view.View
import android.widget.TextView
import java.util.TimeZone

/**
 * Home clock ticking plus the clock-change and package-change receivers.
 * UI thread only.
 */
internal class SystemEvents(private val activity: LauncherActivity) {

    private val clockFmt = ClockFormatter()
    private var is24Hour = false
    private var clockRunning = false
    private var timeReceiverRegistered = false

    private val clockTick = object : Runnable {
        override fun run() {
            if (activity.destroyed || !clockRunning) return
            val now = System.currentTimeMillis()
            tickClock(now)
            activity.uiHandler.postDelayed(this, ClockFormatter.nextMinuteDelay(now))
        }
    }

    private fun tickClock(now: Long) {
        val view = activity.clockView ?: return
        if (!clockFmt.shouldRepaint(now, true, is24Hour)) return
        view.setText(clockFmt.format(now, true, is24Hour), TextView.BufferType.SPANNABLE)
    }

    /** Re-reads the 12/24-hour preference, then starts the minute tick if idle. */
    fun startClock() {
        val detected = DateFormat.is24HourFormat(activity)
        if (detected != is24Hour) {
            is24Hour = detected
            clockFmt.reset()
        }
        activity.clockView?.visibility = View.VISIBLE
        if (!clockRunning) {
            clockRunning = true
            clockFmt.reset()
            val now = System.currentTimeMillis()
            tickClock(now)
            activity.uiHandler.postDelayed(clockTick, ClockFormatter.nextMinuteDelay(now))
        }
    }

    fun stopClock() {
        clockRunning = false
        activity.uiHandler.removeCallbacks(clockTick)
    }

    /** Forces the next paint, for when the clock view has been restyled. */
    fun repaintClock() {
        clockFmt.reset()
        tickClock(System.currentTimeMillis())
    }

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (activity.destroyed) return
            // Also fires when the 24-hour setting flips without pausing the launcher.
            is24Hour = DateFormat.is24HourFormat(context)
            // The formatter's Calendar captures its zone once.
            clockFmt.setTimeZone(TimeZone.getDefault())
            clockFmt.reset()
            val now = System.currentTimeMillis()
            tickClock(now)
            if (clockRunning) {
                activity.uiHandler.removeCallbacks(clockTick)
                activity.uiHandler.postDelayed(clockTick, ClockFormatter.nextMinuteDelay(now))
            }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action
            if (action == Intent.ACTION_PACKAGE_REPLACED ||
                action == Intent.ACTION_PACKAGE_CHANGED ||
                action == Intent.ACTION_PACKAGE_REMOVED
            ) {
                // Some stripped-down ROMs send a null package name.
                val pkg = intent.data?.schemeSpecificPart
                if (pkg != null) invalidate(pkg)
            }
            activity.pkgChangedWhilePaused = true
            activity.keymapPickerBuiltSize = -1
            activity.keymapHideBuiltSize = -1
            activity.keymapRowsNeedEqualize = true
            // While paused, onResume runs the reconcile instead.
            if (activity.uiPaused) return
            val shelf = activity.shelf ?: return
            shelf.removeCallbacks(activity.pkgReloadRunnable)
            shelf.postDelayed(activity.pkgReloadRunnable, 400)
        }
    }

    private fun invalidate(pkg: String) {
        activity.iconCache?.remove(pkg)
        activity.iconInflight.remove(pkg)
        activity.bannerCache?.remove(pkg)
        activity.bannerInflight.remove(pkg)
        activity.pendingIconInvalidations.add(pkg)
        activity.iconDiskCache?.delete(pkg)
    }

    // Registration is best-effort: some hardened TV ROMs throw here.
    fun registerPackageReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        try {
            register(packageReceiver, filter)
        } catch (_: SecurityException) {
        } catch (_: IllegalStateException) {
        }
    }

    fun unregisterPackageReceiver() = unregister(packageReceiver)

    fun registerTimeReceiver() {
        if (timeReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        try {
            register(timeReceiver, filter)
            timeReceiverRegistered = true
        } catch (_: SecurityException) {
        } catch (_: IllegalStateException) {
        }
    }

    fun unregisterTimeReceiver() {
        if (!timeReceiverRegistered) return
        unregister(timeReceiver)
        timeReceiverRegistered = false
    }

    private fun register(receiver: BroadcastReceiver, filter: IntentFilter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            activity.registerReceiver(receiver, filter)
        }
    }

    private fun unregister(receiver: BroadcastReceiver) {
        try {
            activity.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
        } catch (_: SecurityException) {
        }
    }
}
