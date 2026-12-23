@file:JvmName("Toolbar")

package dev.lite.launcher

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.provider.Settings
import android.view.KeyEvent
import android.view.SoundEffectConstants
import android.view.View

internal fun LauncherActivity.buildNetBtn(sz: Int): View {
    val activity = this
    val v = object : View(activity) {
        private val fill = activity.makeBtnPaint(true)
        private val stroke = activity.makeBtnStrokePaint()
        private val bgFocus = activity.makeBgFocusPaint()
        private val rim = activity.makeRimPaint()
        private val oval = RectF()
        private val slice = Path()

        override fun onDraw(c: Canvas) {
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return

            val focused = isFocused
            val scale = if (focused) 1f else 0.86f
            val cx = w / 2f
            val cy = h / 2f
            val r = minOf(cx, cy) * scale

            if (focused) {
                c.drawCircle(cx, cy, r, bgFocus)
                c.drawCircle(cx, cy, r - rim.strokeWidth / 2f, rim)
            }
            val symbolColor = if (focused) 0xFF0F0F12.toInt() else 0xFFFFFFFF.toInt()

            val ic = r * 0.96f
            val vx = cx
            val vy = cy + ic * 0.46f
            val rad = ic * 1.02f
            val half = 46f
            oval.set(vx - rad, vy - rad, vx + rad, vy + rad)
            slice.reset()
            slice.moveTo(vx, vy)
            slice.arcTo(oval, 270f - half, half * 2f)
            slice.close()

            val strokeW = maxOf(activity.dp(1).toFloat(), ic * 0.11f)
            if (!focused) {
                val sh = maxOf(1f, activity.density) * 1.5f
                c.save()
                c.translate(0f, sh)
                if (activity.wifiConnected) {
                    fill.color = 0x59000000
                    fill.style = Paint.Style.FILL
                    c.drawPath(slice, fill)
                } else {
                    stroke.color = 0x59000000
                    stroke.style = Paint.Style.STROKE
                    stroke.strokeWidth = strokeW
                    stroke.strokeJoin = Paint.Join.ROUND
                    stroke.strokeCap = Paint.Cap.ROUND
                    c.drawPath(slice, stroke)
                }
                c.restore()
            }

            if (activity.wifiConnected) {
                fill.color = symbolColor
                fill.style = Paint.Style.FILL
                c.drawPath(slice, fill)
            } else {
                stroke.color = symbolColor
                stroke.style = Paint.Style.STROKE
                stroke.strokeWidth = strokeW
                stroke.strokeJoin = Paint.Join.ROUND
                stroke.strokeCap = Paint.Cap.ROUND
                c.drawPath(slice, stroke)
            }
        }
    }

    applyPillStyle(v)
    v.setOnClickListener { openNetSettings() }
    v.alpha = 0.6f
    v.setOnFocusChangeListener { view, focused ->
        view.animate().cancel()
        view.animate()
            .scaleX(if (focused) LauncherActivity.BTN_FOCUS_SCALE else 1f)
            .scaleY(if (focused) LauncherActivity.BTN_FOCUS_SCALE else 1f)
            .alpha(if (focused) 1f else 0.6f)
            .setDuration(100)
            .setInterpolator(LauncherActivity.FOCUS_EASE)
            .start()
        view.invalidate()
    }
    v.setOnKeyListener { _, kc, ev ->
        if (ev.action != KeyEvent.ACTION_DOWN) {
            false
        } else {
            when (kc) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val sd = shelf
                    if (sd != null) sd.requestFocusOnIndex(0)
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val sl = shelf
                    if (sl != null) sl.requestFocusOnIndex(sl.lastIndex())
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val mb = mapperBtnView
                    if (mb != null) {
                        mb.requestFocus()
                        true
                    } else {
                        val sr = shelf
                        if (sr != null) sr.requestFocusOnIndex(0)
                        true
                    }
                }
                else -> false
            }
        }
    }
    return v
}

internal fun LauncherActivity.buildMapperBtn(sz: Int): View {
    val activity = this
    val v = object : View(activity) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bgFocus = activity.makeBgFocusPaint()
        private val rim = activity.makeRimPaint()

        override fun onDraw(c: Canvas) {
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return

            val focused = isFocused
            val scale = if (focused) 1f else 0.86f
            val cx = w / 2f
            val cy = h / 2f
            val r = minOf(cx, cy) * scale

            if (focused) {
                c.drawCircle(cx, cy, r, bgFocus)
                c.drawCircle(cx, cy, r - rim.strokeWidth / 2f, rim)
                ToolbarStyle.drawGearGlyph(
                    c, cx, cy, r,
                    ToolbarStyle.SYMBOL_FOCUSED, bgFocus.color, fill
                )
            } else {
                val sh = maxOf(1f, activity.density) * 1.5f
                ToolbarStyle.drawGearGlyph(
                    c, cx, cy + sh, r,
                    0x59000000, 0x59000000, fill
                )
                ToolbarStyle.drawGearGlyph(
                    c, cx, cy, r,
                    ToolbarStyle.SYMBOL_IDLE, 0x00000000, fill
                )
            }
        }
    }

    applyPillStyle(v)
    v.setOnClickListener { view ->
        view.playSoundEffect(SoundEffectConstants.CLICK)
        showSettingsPanel()
    }
    v.setOnLongClickListener { view ->
        view.playSoundEffect(SoundEffectConstants.CLICK)
        openSystemSettings()
        true
    }
    v.alpha = 0.6f
    v.setOnFocusChangeListener { view, focused ->
        view.animate().cancel()
        view.animate()
            .scaleX(if (focused) LauncherActivity.BTN_FOCUS_SCALE else 1f)
            .scaleY(if (focused) LauncherActivity.BTN_FOCUS_SCALE else 1f)
            .alpha(if (focused) 1f else 0.6f)
            .setDuration(100)
            .setInterpolator(LauncherActivity.FOCUS_EASE)
            .start()
        view.invalidate()
    }
    v.setOnKeyListener { _, kc, ev ->
        if (ev.action != KeyEvent.ACTION_DOWN) {
            false
        } else {
            when (kc) {
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    val s = shelf
                    if (s != null) s.requestFocusOnIndex(s.lastIndex())
                    true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    val nb = netBtn
                    if (nb != null) nb.requestFocus()
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    val sr = shelf
                    if (sr != null) sr.requestFocusOnIndex(0)
                    true
                }
                else -> false
            }
        }
    }
    return v
}

internal fun LauncherActivity.applyPillStyle(v: View) {
    ToolbarStyle.applyPillStyle(v)
}

internal fun LauncherActivity.makeBtnPaint(fill: Boolean): Paint =
    ToolbarStyle.makeBtnPaint(fill)

internal fun LauncherActivity.makeBtnStrokePaint(): Paint =
    ToolbarStyle.makeBtnStrokePaint()

internal fun LauncherActivity.makeBgIdlePaint(): Paint =
    ToolbarStyle.makeBgIdlePaint()

internal fun LauncherActivity.makeBgFocusPaint(): Paint =
    ToolbarStyle.makeBgFocusPaint()

internal fun LauncherActivity.makeRimPaint(): Paint =
    ToolbarStyle.makeRimPaint(density)

internal fun LauncherActivity.openNetSettings() {
    val actions = arrayOf(
        Settings.ACTION_WIFI_SETTINGS,
        Settings.ACTION_WIRELESS_SETTINGS,
        Settings.ACTION_SETTINGS
    )
    for (a in actions) {
        try {
            startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {
        }
    }
    showToast(getString(R.string.toast_no_network_settings))
}

internal fun LauncherActivity.openSystemSettings() {
    try {
        startActivity(
            Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Exception) {
        showToast(getString(R.string.toast_no_settings))
    }
}

internal fun LauncherActivity.registerNetworkCallback() {
    if (netCallback != null) return
    try {
        connMgr = getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager?
        if (connMgr == null) return
        netCallback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(n: android.net.Network) {
                postWifiRefresh()
            }

            override fun onLost(n: android.net.Network) {
                postWifiRefresh()
            }

            override fun onCapabilitiesChanged(
                n: android.net.Network,
                caps: android.net.NetworkCapabilities
            ) {
                postWifiRefresh()
            }
        }
        connMgr!!.registerDefaultNetworkCallback(netCallback!!)
    } catch (_: Exception) {
        netCallback = null
    }
}

internal fun LauncherActivity.unregisterNetworkCallback() {
    if (connMgr != null && netCallback != null) {
        try {
            connMgr!!.unregisterNetworkCallback(netCallback!!)
        } catch (_: Exception) {
        }
    }
    netCallback = null
}

internal fun LauncherActivity.refreshWifiState() {
    val connected = isWifiConnected()
    if (connected != wifiConnected) {
        wifiConnected = connected
        val nb = netBtn
        if (nb != null) nb.invalidate()
    }
}

internal fun LauncherActivity.isWifiConnected(): Boolean {
    return try {
        val cm = connMgr
            ?: getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager?
        if (cm == null) {
            false
        } else {
            val n = cm.activeNetwork
            if (n == null) {
                false
            } else {
                val caps = cm.getNetworkCapabilities(n)
                caps != null &&
                    caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
            }
        }
    } catch (_: Exception) {
        false
    }
}
