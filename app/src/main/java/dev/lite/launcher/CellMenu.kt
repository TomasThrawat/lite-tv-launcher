@file:JvmName("CellMenu")

package dev.lite.launcher

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

internal fun LauncherActivity.ensureMenuOverlay() {
    if (menuOverlay != null) return
    val r = root
    if (r == null) return

    menuOverlay = object : FrameLayout(this@ensureMenuOverlay) {
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            // Consume — prevents tap-through to shelf. Dismiss handled by dispatchTouchEvent.
            return true
        }
    }
    val menuLp = FrameLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP)
    menuLp.gravity = Gravity.TOP or Gravity.START
    menuOverlay!!.layoutParams = menuLp
    menuOverlay!!.visibility = View.GONE
    menuOverlay!!.clipChildren = false
    menuOverlay!!.clipToPadding = false

    val menuCol = android.widget.LinearLayout(this)
    menuCol.orientation = android.widget.LinearLayout.VERTICAL
    menuCol.gravity = Gravity.CENTER_HORIZONTAL

    val menuBg = GradientDrawable()
    menuBg.setColor(0xF21A1A1F.toInt())
    menuBg.cornerRadius = dp(12).toFloat()
    menuBg.setStroke(1, 0x1AFFFFFF)
    menuCol.background = menuBg
    menuCol.setPadding(dp(4), dp(4), dp(4), dp(4))
    menuCol.elevation = dp(8).toFloat()

    val itemRadius = dp(8).toFloat()

    menuHide = TextView(this)
    menuHide!!.setText(R.string.menu_hide)
    menuHide!!.setTextColor(Color.WHITE)
    menuHide!!.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
    menuHide!!.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    menuHide!!.gravity = Gravity.CENTER
    menuHide!!.setPadding(dp(20), dp(11), dp(20), dp(11))
    menuHide!!.isClickable = true
    menuHide!!.isFocusable = false
    menuHide!!.contentDescription = getString(R.string.cd_hide_app)
    val hBg = GradientDrawable()
    hBg.cornerRadius = itemRadius
    hBg.setColor(Color.TRANSPARENT)
    menuHide!!.background = hBg
    menuHide!!.setOnClickListener {
        val h = menuHost
        if (h != null) h.onMenuHide()
    }

    menuUninstall = TextView(this)
    menuUninstall!!.setText(R.string.menu_uninstall)
    menuUninstall!!.setTextColor(0xFFFF6B6B.toInt())
    menuUninstall!!.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
    menuUninstall!!.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    menuUninstall!!.gravity = Gravity.CENTER
    menuUninstall!!.setPadding(dp(20), dp(11), dp(20), dp(11))
    menuUninstall!!.isClickable = true
    menuUninstall!!.isFocusable = false
    menuUninstall!!.contentDescription = getString(R.string.cd_uninstall_app)
    val uBg = GradientDrawable()
    uBg.cornerRadius = itemRadius
    uBg.setColor(Color.TRANSPARENT)
    menuUninstall!!.background = uBg
    menuUninstall!!.setOnClickListener {
        val h = menuHost
        if (h != null) h.onMenuUninstall()
    }

    menuAppInfo = TextView(this)
    menuAppInfo!!.setText(R.string.menu_app_info)
    menuAppInfo!!.setTextColor(Color.WHITE)
    menuAppInfo!!.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
    menuAppInfo!!.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    menuAppInfo!!.gravity = Gravity.CENTER
    menuAppInfo!!.setPadding(dp(20), dp(11), dp(20), dp(11))
    menuAppInfo!!.isClickable = true
    menuAppInfo!!.isFocusable = false
    menuAppInfo!!.contentDescription = getString(R.string.cd_open_app_info)
    val iBg = GradientDrawable()
    iBg.cornerRadius = itemRadius
    iBg.setColor(Color.TRANSPARENT)
    menuAppInfo!!.background = iBg
    menuAppInfo!!.setOnClickListener {
        val h = menuHost
        if (h != null) h.onMenuAppInfo()
    }

    menuMove = TextView(this)
    menuMove!!.setText(R.string.menu_move)
    menuMove!!.setTextColor(Color.WHITE)
    menuMove!!.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
    menuMove!!.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    menuMove!!.gravity = Gravity.CENTER
    menuMove!!.setPadding(dp(20), dp(11), dp(20), dp(11))
    menuMove!!.isClickable = true
    menuMove!!.isFocusable = false
    menuMove!!.contentDescription = getString(R.string.cd_move_app_position)
    val mBg = GradientDrawable()
    mBg.cornerRadius = itemRadius
    mBg.setColor(Color.TRANSPARENT)
    menuMove!!.background = mBg
    menuMove!!.setOnClickListener {
        val h = menuHost
        if (h != null) h.onMenuMove()
    }

    val itemLp = android.widget.LinearLayout.LayoutParams(dp(140), LauncherActivity.WRAP)
    itemLp.bottomMargin = dp(2)
    val itemLp0 = android.widget.LinearLayout.LayoutParams(dp(140), LauncherActivity.WRAP)
    itemLp0.bottomMargin = dp(2)
    menuCol.addView(menuHide, itemLp0)
    menuCol.addView(menuUninstall, itemLp)
    val itemLp2 = android.widget.LinearLayout.LayoutParams(dp(140), LauncherActivity.WRAP)
    itemLp2.bottomMargin = dp(2)
    menuCol.addView(menuAppInfo, itemLp2)
    menuCol.addView(menuMove, android.widget.LinearLayout.LayoutParams(dp(140), LauncherActivity.WRAP))

    menuOverlay!!.addView(menuCol, FrameLayout.LayoutParams(LauncherActivity.WRAP, LauncherActivity.WRAP))
    r.addView(menuOverlay)
}

internal fun LauncherActivity.showContextMenu(cell: View) {
    if (menuOverlay == null || menuHide == null || menuUninstall == null || menuAppInfo == null || menuMove == null) return

    val host = menuHost
    val inputMode = host != null && host.menuAppIsInput()
    val extraVis = if (inputMode) View.GONE else View.VISIBLE
    menuUninstall!!.visibility = extraVis
    menuAppInfo!!.visibility = extraVis
    cell.getLocationOnScreen(menuCellLoc)
    val r = root
    if (r == null) return
    r.getLocationOnScreen(menuRootLoc)

    val sx = cell.scaleX
    val tx = cell.translationX
    val ty = cell.translationY
    val cellCx = (menuCellLoc[0] - menuRootLoc[0]) +
        Math.round(cell.width * sx / 2f) - Math.round(tx)
    val cellRelY = (menuCellLoc[1] - menuRootLoc[1]) - Math.round(ty)

    val rW = if (r.width > 0) r.width else screenW
    val rH = if (r.height > 0) r.height else screenH
    menuOverlay!!.measure(
        View.MeasureSpec.makeMeasureSpec(rW, View.MeasureSpec.AT_MOST),
        View.MeasureSpec.makeMeasureSpec(rH, View.MeasureSpec.AT_MOST)
    )
    val mw = menuOverlay!!.measuredWidth
    val mh = menuOverlay!!.measuredHeight

    val iconTopInRoot = cellRelY + (cachedIcyOffset - bannerHpx / 2f).toInt()
    val iconBotInRoot = iconTopInRoot + bannerHpx

    var menuY = iconTopInRoot - dp(6) - mh
    var menuAbove = true
    if (menuY < dp(8)) {
        menuY = iconBotInRoot + dp(6)
        menuAbove = false
    }
    menuY = min(menuY, r.height - mh - dp(8))
    menuY = max(menuY, dp(8))

    var menuX = cellCx - mw / 2
    menuX = max(dp(8), min(menuX, r.width - mw - dp(8)))

    val lp = menuOverlay!!.layoutParams as FrameLayout.LayoutParams
    lp.leftMargin = menuX
    lp.topMargin = menuY
    lp.gravity = Gravity.TOP or Gravity.START
    menuOverlay!!.layoutParams = lp

    var pivotX = (cellCx - menuX).toFloat()
    pivotX = max(0f, min(pivotX, mw.toFloat()))
    menuOverlay!!.pivotX = pivotX
    menuOverlay!!.pivotY = if (menuAbove) mh.toFloat() else 0f

    val wasVisible = menuOverlay!!.visibility == View.VISIBLE
    menuOverlay!!.animate().cancel()
    menuOverlay!!.visibility = View.VISIBLE
    if (!wasVisible) {
        menuOverlay!!.alpha = 0f
        menuOverlay!!.scaleX = 0.9f
        menuOverlay!!.scaleY = 0.9f
        menuOverlay!!.animate()
            .alpha(1f)
            .scaleX(1f).scaleY(1f)
            .setDuration(130)
            .setInterpolator(LauncherActivity.MENU_IN)
            .withLayer()
            .start()
    } else {
        menuOverlay!!.alpha = 1f
        menuOverlay!!.scaleX = 1f
        menuOverlay!!.scaleY = 1f
    }
    updateMenuHighlight()
}

internal fun LauncherActivity.hideContextMenu() {
    if (menuOverlay == null) return
    if (menuOverlay!!.visibility != View.VISIBLE) return
    val fm = menuOverlay!!
    fm.animate().cancel()
    fm.animate()
        .alpha(0f)
        .scaleX(0.9f).scaleY(0.9f)
        .setDuration(90)
        .setInterpolator(LauncherActivity.MENU_OUT)
        .withLayer()
        .withEndAction {
            if (fm !== menuOverlay) return@withEndAction
            if (fm.alpha > 0.05f) return@withEndAction
            fm.visibility = View.GONE
            fm.alpha = 1f
            fm.scaleX = 1f
            fm.scaleY = 1f
        }
        .start()
}

internal fun LauncherActivity.menuNavSel(cur: Int, dir: Int): Int {
    val input = menuHost != null && menuHost!!.menuAppIsInput()
    val order = if (input) LauncherActivity.MENU_ROWS_INPUT else LauncherActivity.MENU_ROWS_FULL
    var idx = 0
    for (i in order.indices) {
        if (order[i] == cur) {
            idx = i
            break
        }
    }
    idx = max(0, min(order.size - 1, idx + dir))
    return order[idx]
}

internal fun LauncherActivity.updateMenuHighlight() {
    val h = menuHost ?: return
    if (menuHide == null || menuUninstall == null || menuAppInfo == null || menuMove == null) return
    val sel = h.menuSelection()
    val hlWhite = 0xFFEFEFEF.toInt()
    setMenuItemBg(menuHide!!, if (sel == RecyclingShelfView.MENU_HIDE) hlWhite else Color.TRANSPARENT)
    setMenuItemBg(menuUninstall!!, if (sel == RecyclingShelfView.MENU_UNINSTALL) hlWhite else Color.TRANSPARENT)
    setMenuItemBg(menuAppInfo!!, if (sel == RecyclingShelfView.MENU_APP_INFO) hlWhite else Color.TRANSPARENT)
    setMenuItemBg(menuMove!!, if (sel == RecyclingShelfView.MENU_MOVE) hlWhite else Color.TRANSPARENT)
    menuHide!!.setTextColor(if (sel == RecyclingShelfView.MENU_HIDE) 0xFF111114.toInt() else 0xCCFFFFFF.toInt())
    menuUninstall!!.setTextColor(if (sel == RecyclingShelfView.MENU_UNINSTALL) 0xFFC0202A.toInt() else 0xCCFF6B6B.toInt())
    menuAppInfo!!.setTextColor(if (sel == RecyclingShelfView.MENU_APP_INFO) 0xFF111114.toInt() else 0xCCFFFFFF.toInt())
    menuMove!!.setTextColor(if (sel == RecyclingShelfView.MENU_MOVE) 0xFF111114.toInt() else 0xCCFFFFFF.toInt())
}

internal fun LauncherActivity.setMenuItemBg(tv: TextView, color: Int) {
    val d = tv.background
    if (d is GradientDrawable) {
        d.setColor(color)
        return
    }
    val g = GradientDrawable()
    g.cornerRadius = dp(8).toFloat()
    g.setColor(color)
    tv.background = g
}
