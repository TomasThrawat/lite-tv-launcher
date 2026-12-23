@file:JvmName("KeymapOverlay")

package dev.lite.launcher

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.SparseArray
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.Interpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.util.Collections

internal fun LauncherActivity.buildKeymapOverlay() {
    val r = root
    if (r == null) return

    val activity = this
    val ov = object : FrameLayout(this) {
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.action == MotionEvent.ACTION_DOWN) {
                val c = activity.keymapCard
                if (c != null) {
                    val x = ev.x
                    val y = ev.y
                    val l = c.x
                    val t = c.y
                    val rt = l + c.width
                    val b = t + c.height
                    if (x < l || x > rt || y < t || y > b) {
                        activity.hideKeymapOverlay()
                        return true
                    }
                }
            }
            return true
        }
    }
    ov.setLayoutParams(FrameLayout.LayoutParams(LauncherActivity.MATCH, LauncherActivity.MATCH))
    ov.setClickable(true)
    ov.setFocusable(true)
    ov.setFocusableInTouchMode(true)
    ov.setVisibility(View.GONE)

    val card = android.widget.LinearLayout(this)
    card.orientation = android.widget.LinearLayout.VERTICAL
    val cardBg = android.graphics.drawable.GradientDrawable()
    cardBg.setColor(0xF21A1A1F.toInt())
    cardBg.cornerRadius = dp(14).toFloat()
    cardBg.setStroke(1, 0x1AFFFFFF)
    card.background = cardBg
    card.setPadding(dp(8), dp(8), dp(8), dp(8))
    card.elevation = dp(10).toFloat()
    card.clipChildren = false
    card.clipToPadding = false

    val col = android.widget.LinearLayout(this)
    col.orientation = android.widget.LinearLayout.VERTICAL

    val nameColW = dp(56)
    for (i in 0 until SHORTCUT_LABELS.size) {
        val row = android.widget.LinearLayout(this)
        row.orientation = android.widget.LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(10), dp(7), dp(10), dp(7))
        val rowBg = android.graphics.drawable.GradientDrawable()
        rowBg.cornerRadius = dp(9).toFloat()
        rowBg.setColor(Color.TRANSPARENT)
        row.background = rowBg

        val tag = ShortcutTagView(this, LauncherActivity.SHORTCUT_GLYPHS[i], LauncherActivity.SHORTCUT_TAGS[i])
        val tagLp = android.widget.LinearLayout.LayoutParams(dp(11), dp(11))
        tagLp.setMarginEnd(dp(8))
        row.addView(tag, tagLp)

        val name = TextView(this)
        name.text = SHORTCUT_LABELS[i]
        name.setTextColor(0xCCFFFFFF.toInt())
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        name.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        name.isSingleLine = true
        val nameLp = android.widget.LinearLayout.LayoutParams(nameColW, LauncherActivity.WRAP)
        nameLp.setMarginEnd(dp(12))
        row.addView(name, nameLp)

        val icon = ImageView(this)
        icon.setVisibility(View.GONE)
        LauncherActivity.clipCircular(icon)
        val iconLp = android.widget.LinearLayout.LayoutParams(dp(18), dp(18))
        iconLp.setMarginEnd(dp(8))
        row.addView(icon, iconLp)

        val value = TextView(this)
        value.setTextColor(0x88FFFFFF.toInt())
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        value.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        value.isSingleLine = true
        value.ellipsize = TextUtils.TruncateAt.END
        value.maxWidth = dp(130)
        row.addView(
            value,
            android.widget.LinearLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
        )

        val rowLp = android.widget.LinearLayout.LayoutParams(
            LauncherActivity.WRAP,
            LauncherActivity.WRAP
        )
        rowLp.bottomMargin = dp(2)
        col.addView(row, rowLp)
    }

    val picker = android.widget.LinearLayout(this)
    picker.orientation = android.widget.LinearLayout.VERTICAL
    picker.setVisibility(View.GONE)
    picker.clipChildren = false
    picker.clipToPadding = false

    val pickerTitle = TextView(this)
    pickerTitle.setTextColor(0xFFEFEFEF.toInt())
    pickerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    pickerTitle.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    pickerTitle.letterSpacing = 0.04f
    pickerTitle.setPadding(dp(4), dp(2), dp(4), dp(8))
    picker.addView(pickerTitle)

    val hsv = android.widget.HorizontalScrollView(this)
    hsv.isHorizontalScrollBarEnabled = false
    hsv.overScrollMode = View.OVER_SCROLL_NEVER
    var hsvW = Math.min(dp(540), Math.round(screenW * 0.52f))
    if (hsvW < dp(300)) hsvW = dp(300)
    val hsvLp = android.widget.LinearLayout.LayoutParams(hsvW, LauncherActivity.WRAP)
    picker.addView(hsv, hsvLp)

    val strip = android.widget.LinearLayout(this)
    strip.orientation = android.widget.LinearLayout.HORIZONTAL
    strip.setPadding(dp(2), dp(4), dp(2), dp(4))
    strip.clipChildren = false
    strip.clipToPadding = false
    hsv.clipChildren = false
    hsv.clipToPadding = false
    hsv.addView(
        strip,
        FrameLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
    )

    val hideView = android.widget.LinearLayout(this)
    hideView.orientation = android.widget.LinearLayout.VERTICAL
    hideView.setVisibility(View.GONE)
    hideView.clipChildren = true
    hideView.clipToPadding = true

    val hideTitle = TextView(this)
    hideTitle.setText(R.string.keymap_hide_title)
    hideTitle.setTextColor(0xFFEFEFEF.toInt())
    hideTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    hideTitle.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    hideTitle.letterSpacing = 0.03f
    hideTitle.isSingleLine = true
    hideTitle.ellipsize = TextUtils.TruncateAt.END
    hideTitle.maxWidth = dp(LauncherActivity.HIDE_LABEL_MAX_W_DP) + dp(42)
    hideTitle.setPadding(dp(4), dp(2), dp(4), dp(6))
    hideView.addView(hideTitle)

    val hideRowH = dp(LauncherActivity.HIDE_ROW_H_DP)
    val hideScroll = object : android.widget.ScrollView(this) {
        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val cap = (hideRowH + dp(2)) * LauncherActivity.HIDE_VISIBLE_ROWS
            super.onMeasure(
                wSpec,
                View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST)
            )
        }
    }
    hideScroll.isVerticalScrollBarEnabled = false
    hideScroll.overScrollMode = View.OVER_SCROLL_NEVER
    val hsLp = android.widget.LinearLayout.LayoutParams(
        LauncherActivity.WRAP,
        LauncherActivity.WRAP
    )
    hideView.addView(hideScroll, hsLp)

    val hideStrip = android.widget.LinearLayout(this)
    hideStrip.orientation = android.widget.LinearLayout.VERTICAL
    hideScroll.addView(
        hideStrip,
        FrameLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
    )

    card.addView(col)
    card.addView(picker)
    card.addView(hideView)

    val cardLp = FrameLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
    cardLp.gravity = Gravity.TOP or Gravity.END
    ov.addView(card, cardLp)

    r.addView(ov)
    keymapOverlay = ov
    keymapCard = card
    keymapColumn = col
    keymapPickerView = picker
    keymapPickerTitle = pickerTitle
    keymapPickerHsv = hsv
    keymapPickerStrip = strip
    keymapHideView = hideView
    keymapHideTitle = hideTitle
    keymapHideScroll = hideScroll
    keymapHideStrip = hideStrip
}

internal fun LauncherActivity.showKeymapOverlay() {
    if (destroyed) return
    if (keymapOverlay == null) buildKeymapOverlay()
    val ko = keymapOverlay
    val card = keymapCard
    if (ko == null || card == null) return

    preWarmChipIcons()

    val rv = ringView
    if (rv != null) rv.setVisibility(View.INVISIBLE)

    ensureOverlayBackdropVisible()

    keymapMode = LauncherActivity.KEYMAP_MODE_SLOTS
    keymapSelectedRow = 0
    if (keymapPickerView != null) keymapPickerView!!.setVisibility(View.GONE)
    if (keymapHideView != null) keymapHideView!!.setVisibility(View.GONE)
    if (keymapColumn != null) keymapColumn!!.setVisibility(View.VISIBLE)
    refreshKeymapRows()

    val topMargin = dp(78)
    val rightMargin = dp(20)
    anchorCardUnderGear(card, topMargin, rightMargin)

    ko.setVisibility(View.VISIBLE)
    ko.bringToFront()
    ko.requestFocus()

    card.animate().cancel()
    card.setAlpha(0f)
    card.setScaleX(0.94f)
    card.setScaleY(0.86f)
    card.translationY = -dp(6).toFloat()
    card.post {
        if (card != this@showKeymapOverlay.keymapCard) return@post
        card.setPivotX(card.getWidth().toFloat())
        card.setPivotY(0f)
        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(160)
            .setInterpolator(LauncherActivity.MENU_IN)
            .withLayer()
            .start()
    }
}

internal fun LauncherActivity.hideKeymapOverlay() {
    val ko = keymapOverlay
    val card = keymapCard
    if (ko == null) return

    if (keymapHideDirty) {
        keymapHideDirty = false
        applyShelfApps(shelf)
    }

    if (keymapOpenedFromSettings) {
        keymapOpenedFromSettings = false
        if (card != null) {
            card.animate().cancel()
            card.setAlpha(1f)
            card.setScaleX(1f)
            card.setScaleY(1f)
            card.setTranslationY(0f)
        }
        showSettingsPanel()
        ko.setVisibility(View.GONE)
        return
    }

    keymapMode = LauncherActivity.KEYMAP_MODE_SLOTS
    if (keymapPickerView != null) keymapPickerView!!.setVisibility(View.GONE)
    if (keymapHideView != null) keymapHideView!!.setVisibility(View.GONE)
    if (keymapColumn != null) keymapColumn!!.setVisibility(View.VISIBLE)

    if (card != null) {
        card.animate().cancel()
        card.animate()
            .alpha(0f)
            .scaleX(0.96f)
            .scaleY(0.9f)
            .translationY(-dp(4).toFloat())
            .setDuration(110)
            .setInterpolator(LauncherActivity.MENU_OUT)
            .withLayer()
            .withEndAction {
                if (ko != this@hideKeymapOverlay.keymapOverlay) return@withEndAction
                if (card.getAlpha() > 0.05f) return@withEndAction
                ko.setVisibility(View.GONE)
                card.setAlpha(1f)
                card.setScaleX(1f)
                card.setScaleY(1f)
                card.setTranslationY(0f)
                dismissOverlayBackdropIfIdle()
            }
            .start()
    } else {
        ko.setVisibility(View.GONE)
        dismissOverlayBackdropIfIdle()
    }

    val mb = mapperBtnView
    if (mb != null) mb.requestFocus()
    else {
        val nb = netBtn
        if (nb != null) nb.requestFocus()
    }
}

internal fun LauncherActivity.refreshKeymapRows() {
    val col = keymapColumn
    if (col == null) return
    val rows = SHORTCUT_LABELS.size
    for (i in 0 until rows) {
        val child = col.getChildAt(i)
        if (child !is android.widget.LinearLayout) continue
        val row = child
        val sel = i == keymapSelectedRow
        val kc = LauncherActivity.SHORTCUT_KEYCODES[i]
        val pkg = keyMap.get(kc)

        val name = row.getChildAt(1) as TextView
        val icon = row.getChildAt(2) as ImageView
        val value = row.getChildAt(3) as TextView

        if (pkg == null) {
            value.setText(R.string.keymap_not_assigned)
            icon.setVisibility(View.GONE)
            icon.setImageDrawable(null)
        } else {
            val app = findAppByPackage(pkg)
            value.setText(if (app != null) app.label else pkg)
            val cache = iconCache
            val bmp = if (cache != null) cache.get(pkg) else null
            if (bmp != null) {
                icon.setImageBitmap(bmp)
                icon.setVisibility(View.VISIBLE)
            } else {
                icon.setImageDrawable(null)
                icon.setVisibility(View.INVISIBLE)
            }
        }

        if (sel) {
            name.setTextColor(0xFF111114.toInt())
            value.setTextColor(if (pkg == null) 0xAA111114.toInt() else 0xFF111114.toInt())
        } else {
            name.setTextColor(0xCCFFFFFF.toInt())
            value.setTextColor(if (pkg == null) 0x66FFFFFF.toInt() else 0xC0FFFFFF.toInt())
        }

        val background = row.getBackground()
        if (background is GradientDrawable) {
            background.setColor(if (sel) 0xFFEFEFEF.toInt() else Color.TRANSPARENT)
        }

        val first = row.getChildAt(0)
        if (first is ShortcutTagView) {
            first.setSelectedState(sel)
        }
    }

    if (keymapRowsNeedEqualize) {
        equalizeKeymapRowWidths(col, rows)
        keymapRowsNeedEqualize = false
    }
}

internal fun LauncherActivity.equalizeKeymapRowWidths(
    col: android.widget.LinearLayout,
    rows: Int
) {
    val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    val n = col.getChildCount()
    var max = 0
    for (i in 0 until n) {
        val child = col.getChildAt(i)
        if (child !is android.widget.LinearLayout) continue
        val clp = child.getLayoutParams()
        if (clp != null && clp.width != ViewGroup.LayoutParams.WRAP_CONTENT) {
            clp.width = ViewGroup.LayoutParams.WRAP_CONTENT
            child.setLayoutParams(clp)
        }
        child.measure(spec, spec)
        val width = child.getMeasuredWidth()
        if (width > max) max = width
    }
    if (max <= 0) return

    for (i in 0 until n) {
        val child = col.getChildAt(i)
        if (child !is android.widget.LinearLayout) continue
        val clp = child.getLayoutParams()
        if (clp == null || clp.width == max) continue
        clp.width = max
        child.setLayoutParams(clp)
    }
}

internal fun LauncherActivity.enterAppPicker(rowIdx: Int) {
    val column = keymapColumn
    val pickerView = keymapPickerView
    if (column == null || pickerView == null) return

    keymapPickerSlotRow = rowIdx
    val title = keymapPickerTitle
    if (title != null) {
        title.setText(getString(R.string.keymap_pick_app_for, SHORTCUT_LABELS[rowIdx]))
    }

    if (keymapPickerBuiltSize != appList.size) {
        rebuildPickerChips()
        keymapPickerBuiltSize = appList.size
    } else {
        refreshPickerChipIcons()
    }

    val kc = LauncherActivity.SHORTCUT_KEYCODES[rowIdx]
    val pkg = keyMap.get(kc)
    var idx = 0
    if (pkg != null) {
        for (i in 0 until keymapPickerApps.size) {
            if (keymapPickerApps[i].packageName == pkg) {
                idx = i + 1
                break
            }
        }
    }
    keymapPickerIdx = idx
    keymapPickerLastIdx = -1
    keymapMode = LauncherActivity.KEYMAP_MODE_PICKER
    column.setVisibility(View.GONE)
    pickerView.setVisibility(View.VISIBLE)
}

internal fun LauncherActivity.exitAppPicker() {
    keymapMode = LauncherActivity.KEYMAP_MODE_SLOTS
    keymapPickerView?.setVisibility(View.GONE)
    keymapColumn?.setVisibility(View.VISIBLE)
}

internal fun LauncherActivity.commitAppPickerSelection() {
    val kc = LauncherActivity.SHORTCUT_KEYCODES[keymapPickerSlotRow]
    if (keymapPickerIdx <= 0) {
        keyMap.delete(kc)
    } else {
        val appIdx = keymapPickerIdx - 1
        if (appIdx >= 0 && appIdx < keymapPickerApps.size) {
            keyMap.put(kc, keymapPickerApps[appIdx].packageName)
        }
    }
    saveKeyMap()
    keymapRowsNeedEqualize = true
    refreshKeymapRows()
    exitAppPicker()
}

internal fun LauncherActivity.rebuildPickerChips() {
    val strip = keymapPickerStrip ?: return
    strip.removeAllViews()
    keymapPickerApps.clear()
    keymapPickerApps.addAll(appList)
    Collections.sort(keymapPickerApps) { a, b ->
        java.lang.String.CASE_INSENSITIVE_ORDER.compare(a.label, b.label)
    }
    addPickerChip(strip, getString(R.string.keymap_not_assigned), null, true)
    for (i in 0 until keymapPickerApps.size) {
        val a = keymapPickerApps[i]
        val cache = iconCache
        val bitmap = if (a.tvInputId != null) {
            IconRenderer.generateInputGlyphIcon(dp(20), density)
        } else {
            cache?.get(a.packageName)
        }
        addPickerChip(strip, a.label, bitmap, false)
    }
}

internal fun LauncherActivity.refreshPickerChipIcons() {
    val strip = keymapPickerStrip ?: return
    val cache = iconCache ?: return
    val n = minOf(strip.childCount - 1, keymapPickerApps.size)
    for (i in 0 until n) {
        val chip = strip.getChildAt(i + 1)
        if (chip !is android.widget.LinearLayout) continue
        val view = chip.getChildAt(0)
        if (view !is ImageView) continue
        if (view.visibility == View.VISIBLE && view.drawable != null) continue
        val bitmap = cache.get(keymapPickerApps[i].packageName)
        if (bitmap != null) {
            view.setImageBitmap(bitmap)
            view.visibility = View.VISIBLE
        }
    }
}

internal fun LauncherActivity.onIconLoaded(pkg: String?, bmp: Bitmap?) {
    if (pkg == null || bmp == null) return
    val ko = keymapOverlay ?: return
    if (ko.visibility != View.VISIBLE) return

    if (keymapMode == LauncherActivity.KEYMAP_MODE_HIDE) {
        val strip = keymapHideStrip
        if (strip != null) {
            val rows = minOf(strip.childCount, hideListApps.size)
            for (i in 0 until rows) {
                if (pkg == hideListApps[i].packageName) {
                    setChipIcon(strip.getChildAt(i), 0, bmp)
                    break
                }
            }
        }
    }
    if (keymapMode == LauncherActivity.KEYMAP_MODE_PICKER) {
        val strip = keymapPickerStrip
        if (strip != null) {
            for (i in 0 until keymapPickerApps.size) {
                if (pkg == keymapPickerApps[i].packageName) {
                    if (i + 1 < strip.childCount) {
                        setChipIcon(strip.getChildAt(i + 1), 0, bmp)
                    }
                    break
                }
            }
        }
    }
    if (keymapMode == LauncherActivity.KEYMAP_MODE_SLOTS) {
        var bound = false
        for (i in 0 until keyMap.size()) {
            if (pkg == keyMap.valueAt(i)) {
                bound = true
                break
            }
        }
        if (bound) refreshKeymapRows()
    }
}

internal fun LauncherActivity.setChipIcon(chip: View?, childIdx: Int, bmp: Bitmap) {
    if (chip !is android.widget.LinearLayout) return
    val view = chip.getChildAt(childIdx)
    if (view !is ImageView) return
    view.setImageBitmap(bmp)
    view.visibility = View.VISIBLE
}

internal fun LauncherActivity.addPickerChip(
    strip: android.widget.LinearLayout,
    label: String,
    icon: Bitmap?,
    isNone: Boolean
) {
    val chip = android.widget.LinearLayout(this)
    chip.orientation = android.widget.LinearLayout.HORIZONTAL
    chip.gravity = Gravity.CENTER_VERTICAL
    chip.setPadding(dp(10), dp(7), dp(12), dp(7))
    val bg = GradientDrawable()
    bg.setColor(Color.TRANSPARENT)
    bg.cornerRadius = dp(10).toFloat()
    chip.background = bg

    if (!isNone) {
        val iv = ImageView(this)
        if (icon != null) {
            iv.setImageBitmap(icon)
            iv.visibility = View.VISIBLE
        } else {
            iv.visibility = View.INVISIBLE
        }
        LauncherActivity.clipCircular(iv)
        val ivLp = android.widget.LinearLayout.LayoutParams(dp(20), dp(20))
        ivLp.setMarginEnd(dp(7))
        chip.addView(iv, ivLp)
    }

    val tv = TextView(this)
    tv.text = label
    tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f)
    tv.typeface = Typeface.create(
        if (isNone) "sans-serif" else "sans-serif-medium",
        Typeface.NORMAL
    )
    tv.setTextColor(0x99FFFFFF.toInt())
    tv.isSingleLine = true
    tv.ellipsize = TextUtils.TruncateAt.END
    tv.maxWidth = dp(150)
    chip.addView(tv)

    val clp = android.widget.LinearLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
    clp.setMarginEnd(dp(7))
    strip.addView(chip, clp)
}

internal fun LauncherActivity.refreshKeymapPicker() {
    val strip = keymapPickerStrip ?: return
    val n = strip.childCount
    if (n == 0) return
    val prev = keymapPickerLastIdx
    val curr = keymapPickerIdx
    if (prev < 0) {
        for (i in 0 until n) {
            if (i == curr) continue
            paintPickerChip(strip.getChildAt(i), false, false)
        }
        if (curr >= 0 && curr < n) {
            paintPickerChip(strip.getChildAt(curr), true, true)
        }
    } else if (prev != curr) {
        if (prev < n) paintPickerChip(strip.getChildAt(prev), false, true)
        if (curr >= 0 && curr < n) paintPickerChip(strip.getChildAt(curr), true, true)
    }
    keymapPickerLastIdx = curr
    scrollPickerToSelection()
}

internal fun LauncherActivity.paintPickerChip(chip: View?, sel: Boolean, animate: Boolean) {
    if (chip == null) return
    val bgd = chip.background
    if (bgd is GradientDrawable) {
        bgd.setColor(if (sel) 0xFFEFEFEF.toInt() else Color.TRANSPARENT)
    }
    if (chip is android.widget.LinearLayout) {
        val last = chip.getChildAt(chip.childCount - 1)
        if (last is TextView) {
            last.setTextColor(if (sel) 0xFF111114.toInt() else 0x99FFFFFF.toInt())
        }
    }
    chip.animate().cancel()
    val targetScale = if (sel) 1.05f else 1f
    if (animate) {
        chip.animate()
            .scaleX(targetScale)
            .scaleY(targetScale)
            .setDuration(140)
            .setInterpolator(LauncherActivity.FOCUS_EASE)
            .start()
    } else {
        chip.scaleX = targetScale
        chip.scaleY = targetScale
    }
}

internal fun LauncherActivity.scrollPickerToSelection() {
    val hsv = keymapPickerHsv ?: return
    val strip = keymapPickerStrip ?: return
    if (keymapPickerIdx < 0 || keymapPickerIdx >= strip.childCount) return
    val chip = strip.getChildAt(keymapPickerIdx) ?: return
    if (chip.width == 0) {
        hsv.post { scrollPickerToSelection() }
        return
    }
    val chipLeft = chip.left
    val chipRight = chip.right
    val viewLeft = hsv.scrollX
    val viewRight = viewLeft + hsv.width
    val margin = dp(40)
    if (chipLeft < viewLeft + margin) {
        hsv.smoothScrollTo(maxOf(0, chipLeft - margin), 0)
    } else if (chipRight > viewRight - margin) {
        hsv.smoothScrollTo(chipRight - hsv.width + margin, 0)
    }
}

internal fun LauncherActivity.handleKeymapOverlayKey(ev: KeyEvent): Boolean {
    if (ev.action != KeyEvent.ACTION_DOWN) {
        return !isLetThroughKey(ev.keyCode)
    }
    val kc = ev.keyCode
    if (isLetThroughKey(kc)) return false
    if (keymapMode == LauncherActivity.KEYMAP_MODE_PICKER) return handleKeymapPickerKey(kc)
    if (keymapMode == LauncherActivity.KEYMAP_MODE_HIDE) return handleKeymapHideKey(kc)
    return handleKeymapSlotsKey(kc)
}

internal fun isLetThroughKey(kc: Int): Boolean =
    when (kc) {
        KeyEvent.KEYCODE_VOLUME_UP,
        KeyEvent.KEYCODE_VOLUME_DOWN,
        KeyEvent.KEYCODE_VOLUME_MUTE,
        KeyEvent.KEYCODE_POWER,
        KeyEvent.KEYCODE_SLEEP,
        KeyEvent.KEYCODE_WAKEUP,
        KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS -> true
        else -> false
    }

internal fun LauncherActivity.handleKeymapSlotsKey(kc: Int): Boolean {
    val rows = SHORTCUT_LABELS.size
    when (kc) {
        KeyEvent.KEYCODE_DPAD_UP -> {
            keymapSelectedRow = (keymapSelectedRow - 1 + rows) % rows
            refreshKeymapRows()
            return true
        }
        KeyEvent.KEYCODE_DPAD_DOWN -> {
            keymapSelectedRow = (keymapSelectedRow + 1) % rows
            refreshKeymapRows()
            return true
        }
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_BUTTON_A -> {
            enterAppPicker(keymapSelectedRow)
            return true
        }
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_ESCAPE -> {
            hideKeymapOverlay()
            return true
        }
    }
    return true
}

internal fun LauncherActivity.handleKeymapPickerKey(kc: Int): Boolean {
    val strip = keymapPickerStrip
    val n = strip?.childCount ?: 0
    when (kc) {
        KeyEvent.KEYCODE_DPAD_LEFT -> {
            if (n > 0) keymapPickerIdx = maxOf(0, keymapPickerIdx - 1)
            refreshKeymapPicker()
            return true
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> {
            if (n > 0) keymapPickerIdx = minOf(n - 1, keymapPickerIdx + 1)
            refreshKeymapPicker()
            return true
        }
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_BUTTON_A -> {
            commitAppPickerSelection()
            return true
        }
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_ESCAPE -> {
            exitAppPicker()
            return true
        }
    }
    return true
}

internal fun LauncherActivity.enterHideManager() {
    if (keymapColumn == null || keymapHideView == null) return
    buildHideChips()
    val n = hideListApps.size
    keymapHideIdx = if (n > 0) 0 else -1
    keymapHideLastIdx = -1
    keymapMode = LauncherActivity.KEYMAP_MODE_HIDE
    keymapColumn?.visibility = View.GONE
    keymapPickerView?.visibility = View.GONE
    keymapHideView?.visibility = View.VISIBLE
    refreshHideStrip()
    val sv = keymapHideScroll
    sv?.post { scrollHideToSelection() }
}

internal fun LauncherActivity.exitHideManager() {
    if (hideManagerSkipSlotsOnExit) {
        hideManagerSkipSlotsOnExit = false
        hideKeymapOverlay()
        return
    }
    keymapMode = LauncherActivity.KEYMAP_MODE_SLOTS
    keymapHideView?.visibility = View.GONE
    keymapColumn?.visibility = View.VISIBLE
    keymapSelectedRow = 0
    refreshKeymapRows()
}

internal fun LauncherActivity.buildHideChips() {
    val strip = keymapHideStrip ?: return
    strip.removeAllViews()
    hideListApps.clear()
    for (i in 0 until appList.size) {
        val app = appList[i]
        if (hiddenApps.contains(app.packageName)) hideListApps.add(app)
    }
    Collections.sort(hideListApps) { a, b ->
        java.lang.String.CASE_INSENSITIVE_ORDER.compare(a.label, b.label)
    }
    for (i in 0 until hideListApps.size) {
        val app = hideListApps[i]
        val cache = iconCache
        val bitmap = if (app.tvInputId != null) {
            IconRenderer.generateInputGlyphIcon(dp(22), density)
        } else {
            cache?.get(app.packageName)
        }
        addHideRow(strip, app.label, bitmap)
    }
    if (hideListApps.isEmpty()) {
        addHidePlaceholderRow(strip, getString(R.string.keymap_hide_empty))
    }
    keymapHideBuiltSize = appList.size
}

internal fun LauncherActivity.addHidePlaceholderRow(
    list: android.widget.LinearLayout,
    text: String
) {
    val tv = TextView(this)
    tv.text = text
    tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
    tv.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    tv.setTextColor(0x80FFFFFF.toInt())
    tv.isSingleLine = true
    tv.setPadding(dp(10), dp(7), dp(12), dp(7))
    val lp = android.widget.LinearLayout.LayoutParams(LauncherActivity.WRAP, dp(LauncherActivity.HIDE_ROW_H_DP))
    list.addView(tv, lp)
}

internal fun LauncherActivity.refreshHideChipIcons() {
    val strip = keymapHideStrip ?: return
    val cache = iconCache ?: return
    val n = minOf(strip.childCount, hideListApps.size)
    for (i in 0 until n) {
        val chip = strip.getChildAt(i)
        if (chip !is android.widget.LinearLayout) continue
        val view = chip.getChildAt(0)
        if (view !is ImageView) continue
        if (view.visibility == View.VISIBLE && view.drawable != null) continue
        val bitmap = cache.get(hideListApps[i].packageName)
        if (bitmap != null) {
            view.setImageBitmap(bitmap)
            view.visibility = View.VISIBLE
        }
    }
}

internal fun LauncherActivity.addHideRow(
    list: android.widget.LinearLayout,
    label: String,
    icon: Bitmap?
) {
    val row = android.widget.LinearLayout(this)
    row.orientation = android.widget.LinearLayout.HORIZONTAL
    row.gravity = Gravity.CENTER_VERTICAL
    row.setPadding(dp(10), dp(7), dp(12), dp(7))
    val bg = GradientDrawable()
    bg.setColor(Color.TRANSPARENT)
    bg.cornerRadius = dp(9).toFloat()
    row.background = bg

    val iv = ImageView(this)
    if (icon != null) {
        iv.setImageBitmap(icon)
        iv.visibility = View.VISIBLE
    } else {
        iv.visibility = View.INVISIBLE
    }
    LauncherActivity.clipCircular(iv)
    val ivLp = android.widget.LinearLayout.LayoutParams(dp(22), dp(22))
    ivLp.setMarginEnd(dp(10))
    row.addView(iv, ivLp)

    val tv = TextView(this)
    tv.text = label
    tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
    tv.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    tv.setTextColor(0x99FFFFFF.toInt())
    tv.isSingleLine = true
    tv.ellipsize = TextUtils.TruncateAt.END
    tv.maxWidth = dp(LauncherActivity.HIDE_LABEL_MAX_W_DP)
    val tvLp = android.widget.LinearLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
    row.addView(tv, tvLp)

    val rlp = android.widget.LinearLayout.LayoutParams(
        LauncherActivity.MATCH,
        dp(LauncherActivity.HIDE_ROW_H_DP)
    )
    rlp.bottomMargin = dp(2)
    list.addView(row, rlp)
}

internal fun LauncherActivity.refreshHideStrip() {
    val strip = keymapHideStrip ?: return
    val n = strip.childCount
    if (n == 0) return
    val prev = keymapHideLastIdx
    val curr = keymapHideIdx
    if (prev < 0) {
        for (i in 0 until n) {
            paintHideRow(strip.getChildAt(i), i == curr, false, false)
        }
    } else if (prev != curr) {
        if (prev >= 0 && prev < n) paintHideRow(strip.getChildAt(prev), false, false, true)
        if (curr >= 0 && curr < n) paintHideRow(strip.getChildAt(curr), true, false, true)
    }
    keymapHideLastIdx = curr
    scrollHideToSelection()
}

internal fun LauncherActivity.paintHideRow(row: View?, sel: Boolean, hidden: Boolean, animate: Boolean) {
    if (row == null) return
    val bgd = row.background
    if (bgd is GradientDrawable) {
        bgd.setColor(if (sel) 0xFFEFEFEF.toInt() else Color.TRANSPARENT)
    }
    if (row is android.widget.LinearLayout) {
        val last = row.getChildAt(row.childCount - 1)
        if (last is TextView) {
            if (sel) last.setTextColor(0xFF111114.toInt())
            else last.setTextColor(if (hidden) 0x66FFFFFF else 0x99FFFFFF.toInt())
            var flags = last.paintFlags
            if (hidden) flags = flags or Paint.STRIKE_THRU_TEXT_FLAG
            else flags = flags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            last.paintFlags = flags
        }
    }
}

internal fun LauncherActivity.toggleSelectedHide() {
    val idx = keymapHideIdx
    if (idx < 0 || idx >= hideListApps.size) return
    val pkg = hideListApps[idx].packageName
    val unhidden = hideListApps[idx]
    hiddenApps.remove(pkg)
    saveHiddenApps()
    repositionUnhiddenIntoDrawer(unhidden)
    keymapHideDirty = true
    buildHideChips()
    val n = hideListApps.size
    keymapHideIdx = if (n > 0) minOf(idx, n - 1) else -1
    keymapHideLastIdx = -1
    refreshHideStrip()
}

internal fun LauncherActivity.repositionUnhiddenIntoDrawer(app: AppInfo?) {
    if (app == null) return
    val hc = effectiveHomeCount(countVisible(appList))
    if (!appList.remove(app)) return
    var seen = 0
    var insertAt = appList.size
    for (i in 0 until appList.size) {
        if (!hiddenApps.contains(appList[i].packageName)) {
            if (seen == hc) {
                insertAt = i
                break
            }
            seen++
        }
    }
    appList.add(insertAt, app)
    saveOrder()
}

internal fun LauncherActivity.scrollHideToSelection() {
    val sv = keymapHideScroll ?: return
    val strip = keymapHideStrip ?: return
    if (keymapHideIdx < 0 || keymapHideIdx >= strip.childCount) return
    val row = strip.getChildAt(keymapHideIdx) ?: return
    if (row.height == 0) {
        sv.post { scrollHideToSelection() }
        return
    }
    val top = row.top
    val bottom = row.bottom
    val viewTop = sv.scrollY
    val viewBottom = viewTop + sv.height
    val margin = dp(6)
    if (top < viewTop + margin) {
        sv.smoothScrollTo(0, maxOf(0, top - margin))
    } else if (bottom > viewBottom - margin) {
        sv.smoothScrollTo(0, bottom - sv.height + margin)
    }
}

internal fun LauncherActivity.handleKeymapHideKey(kc: Int): Boolean {
    val n = hideListApps.size
    when (kc) {
        KeyEvent.KEYCODE_DPAD_UP -> {
            if (n > 0) keymapHideIdx = maxOf(0, keymapHideIdx - 1)
            refreshHideStrip()
            return true
        }
        KeyEvent.KEYCODE_DPAD_DOWN -> {
            if (n > 0) keymapHideIdx = minOf(n - 1, keymapHideIdx + 1)
            refreshHideStrip()
            return true
        }
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_BUTTON_A -> {
            toggleSelectedHide()
            return true
        }
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_ESCAPE -> {
            exitHideManager()
            return true
        }
    }
    return true
}
