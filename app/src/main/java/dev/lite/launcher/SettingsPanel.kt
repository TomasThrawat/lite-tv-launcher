@file:JvmName("SettingsPanel")

package dev.lite.launcher

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.text.TextUtils

internal fun LauncherActivity.equalizeSettingsRowWidths(col: android.widget.LinearLayout) {
    var max = 0
    for (i in 0 until col.childCount) {
        val child = col.getChildAt(i)
        if (child !is android.widget.LinearLayout) continue
        child.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val w = child.measuredWidth
        if (w > max) max = w
    }
    if (max <= 0) return
    for (i in 0 until col.childCount) {
        val child = col.getChildAt(i)
        if (child !is android.widget.LinearLayout) continue
        val lp = child.layoutParams ?: continue
        lp.width = max
        child.layoutParams = lp
    }
}

internal fun LauncherActivity.buildSettingsPanel() {
    val r = root
    if (r == null) return
    val ov = object : FrameLayout(this) {
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.action == MotionEvent.ACTION_DOWN) {
                val c = settingsCard
                if (c != null) {
                    val x = ev.x
                    val y = ev.y
                    val l = c.x
                    val t = c.y
                    val rt = l + c.width
                    val b = t + c.height
                    if (x < l || x > rt || y < t || y > b) {
                        hideSettingsPanel()
                        return true
                    }
                }
            }
            return super.onTouchEvent(ev)
        }
    }
    ov.layoutParams = FrameLayout.LayoutParams(LauncherActivity.MATCH, LauncherActivity.MATCH)
    ov.visibility = View.GONE
    ov.isClickable = true
    ov.isFocusable = true

    val card = android.widget.LinearLayout(this)
    card.orientation = android.widget.LinearLayout.VERTICAL
    val cardBg = GradientDrawable()
    cardBg.setColor(0xF21A1A1F.toInt())
    cardBg.setStroke(Math.max(1, dp(1) / 2), 0x1AFFFFFF)
    cardBg.cornerRadius = dp(18).toFloat()
    card.background = cardBg
    card.setPadding(dp(8), dp(7), dp(8), dp(7))
    card.clipChildren = false
    card.clipToPadding = false

    val col = android.widget.LinearLayout(this)
    col.orientation = android.widget.LinearLayout.VERTICAL
    col.clipChildren = false
    col.clipToPadding = false

    card.addView(col, android.widget.LinearLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP))
    val cardLp = FrameLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
    cardLp.gravity = Gravity.TOP or Gravity.END
    card.layoutParams = cardLp
    ov.addView(card)
    r.addView(ov)
    settingsOverlay = ov
    settingsCard = card
    settingsColumn = col
    rebuildSettingsColumn()
}

internal fun LauncherActivity.rebuildSettingsColumn() {
    val col = settingsColumn ?: return
    col.removeAllViews()
    for (rowId in LauncherActivity.SROWS_MAIN) {
        val row = android.widget.LinearLayout(this)
        row.orientation = android.widget.LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(10), dp(7), dp(10), dp(7))
        val rowBg = GradientDrawable()
        rowBg.cornerRadius = dp(9).toFloat()
        rowBg.setColor(Color.TRANSPARENT)
        row.background = rowBg

        val label = TextView(this)
        label.setText(settingsRowLabelRes(rowId))
        label.setTextColor(0xCCFFFFFF.toInt())
        label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
        label.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        label.isSingleLine = true
        label.ellipsize = TextUtils.TruncateAt.END
        val labelLp = android.widget.LinearLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
        labelLp.setMarginEnd(0)
        row.addView(label, labelLp)

        val rowLp = android.widget.LinearLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
        rowLp.bottomMargin = dp(2)
        col.addView(row, rowLp)
    }
    for (i in 0 until col.childCount) {
        val idx = i
        val row = col.getChildAt(i)
        row.isClickable = true
        row.setOnClickListener { v ->
            v.playSoundEffect(SoundEffectConstants.CLICK)
            settingsSelectedRow = idx
            refreshSettingsRows()
            activateSettingsAt(idx)
        }
    }
    col.post {
        if (col != settingsColumn) return@post
        equalizeSettingsRowWidths(col)
    }
}

internal fun LauncherActivity.showSettingsPanel() {
    if (destroyed) return
    if (settingsOverlay == null) buildSettingsPanel()
    val ov = settingsOverlay
    val card = settingsCard
    if (ov == null || card == null) return

    val rv = ringView
    if (rv != null) rv.visibility = View.INVISIBLE

    ensureOverlayBackdropVisible()

    rebuildSettingsColumn()
    settingsSelectedRow = mainRowIndex(pendingSettingsCursor)
    pendingSettingsCursor = LauncherActivity.SR_HIDE_APPS
    refreshSettingsRows()

    anchorCardUnderGear(card, dp(78), dp(20))

    ov.visibility = View.VISIBLE
    ov.bringToFront()
    ov.requestFocus()

    card.animate().cancel()
    card.alpha = 0f
    card.scaleX = 0.94f
    card.scaleY = 0.86f
    card.translationY = -dp(6).toFloat()
    card.post {
        if (card != settingsCard) return@post
        card.pivotX = card.width.toFloat()
        card.pivotY = 0f
        card.animate()
            .alpha(1f)
            .scaleX(1f).scaleY(1f)
            .translationY(0f)
            .setDuration(160)
            .setInterpolator(LauncherActivity.MENU_IN)
            .withLayer()
            .start()
    }
}

internal fun LauncherActivity.hideSettingsPanel() {
    val ov = settingsOverlay
    val card = settingsCard
    if (ov == null) return
    if (card != null) {
        card.animate().cancel()
        card.animate()
            .alpha(0f)
            .scaleX(0.96f).scaleY(0.9f)
            .translationY(-dp(4).toFloat())
            .setDuration(110)
            .setInterpolator(LauncherActivity.MENU_OUT)
            .withLayer()
            .withEndAction {
                if (ov != settingsOverlay) return@withEndAction
                ov.visibility = View.GONE
                dismissOverlayBackdropIfIdle()
            }
            .start()
    } else {
        ov.visibility = View.GONE
        dismissOverlayBackdropIfIdle()
    }
    val mb = mapperBtnView
    if (mb != null) mb.requestFocus()
    else {
        val nb = netBtn
        if (nb != null) nb.requestFocus()
    }
}

internal fun LauncherActivity.refreshSettingsRows() {
    val col = settingsColumn ?: return
    val hlWhite = 0xFFEFEFEF.toInt()
    val idleBg = Color.TRANSPARENT
    val idleTx = 0xCCFFFFFF.toInt()
    val selTx = 0xFF111114.toInt()
    for (i in 0 until col.childCount) {
        val child = col.getChildAt(i)
        if (child !is android.widget.LinearLayout) continue
        val row = child
        val sel = i == settingsSelectedRow
        val bg = row.background
        if (bg is GradientDrawable) {
            bg.setColor(if (sel) hlWhite else idleBg)
        }
        val labelView = row.getChildAt(0)
        if (labelView is TextView) {
            labelView.setTextColor(if (sel) selTx else idleTx)
        }
    }
    col.post {
        if (col != settingsColumn) return@post
        equalizeSettingsRowWidths(col)
    }
}

internal fun LauncherActivity.handleSettingsKey(kc: Int): Boolean {
    val n = LauncherActivity.SROWS_MAIN.size
    when (kc) {
        KeyEvent.KEYCODE_DPAD_UP -> {
            if (n > 0) settingsSelectedRow = (settingsSelectedRow - 1 + n) % n
            refreshSettingsRows()
            return true
        }
        KeyEvent.KEYCODE_DPAD_DOWN -> {
            if (n > 0) settingsSelectedRow = (settingsSelectedRow + 1) % n
            refreshSettingsRows()
            return true
        }
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT -> return true
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_BUTTON_A -> {
            activateSettingsAt(settingsSelectedRow)
            return true
        }
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_ESCAPE -> {
            hideSettingsPanel()
            return true
        }
    }
    if (KeymapOverlay.isLetThroughKey(kc)) return false
    return true
}

internal fun LauncherActivity.activateSettingsAt(index: Int) {
    val rows = LauncherActivity.SROWS_MAIN
    if (index < 0 || index >= rows.size) return
    activateSettingsRowId(rows[index])
}

internal fun LauncherActivity.activateSettingsRowId(rowId: Int) {
    when (rowId) {
        LauncherActivity.SR_HIDE_APPS -> {
            pendingSettingsCursor = LauncherActivity.SR_HIDE_APPS
            keymapOpenedFromSettings = true
            hideManagerSkipSlotsOnExit = true
            hideSettingsPanel()
            KeymapOverlay.showKeymapOverlay(this)
            KeymapOverlay.enterHideManager(this)
        }
        LauncherActivity.SR_KEYMAP -> {
            pendingSettingsCursor = LauncherActivity.SR_KEYMAP
            keymapOpenedFromSettings = true
            hideSettingsPanel()
            KeymapOverlay.showKeymapOverlay(this)
        }
        LauncherActivity.SR_SYSTEM -> {
            hideSettingsPanel()
            openSystemSettings()
        }
        LauncherActivity.SR_SET_WALLPAPER -> {
            hideSettingsPanel()
            openStoragePicker()
        }
        else -> Unit
    }
}
