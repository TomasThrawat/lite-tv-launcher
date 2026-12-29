@file:JvmName("LauncherLayout")

package com.launcher

import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * Builds the home screen view tree and stores the views on the activity. Z-order:
 * wallpapers, shelf, clock, backdrop, toolbar, drawer, ring. The reorder context
 * menu is built lazily on first reorder, not here.
 */
internal fun LauncherActivity.buildLayout(): View {
    val match = LauncherActivity.MATCH
    val wrap = LauncherActivity.WRAP

    root = FrameLayout(this)
    root.layoutParams = ViewGroup.LayoutParams(match, match)
    root.setBackgroundColor(Color.BLACK)
    root.setClipChildren(false)
    root.setClipToPadding(false)
    root.layoutDirection = View.LAYOUT_DIRECTION_LTR

    // No persistent hardware layer on the wallpapers: it costs a screen-sized GPU
    // buffer each, only to speed up a 200 ms cross-fade.
    // BACK is added first (below); the cross-fade raises its alpha, then swaps them.
    wallpaperBack = ImageView(this)
    wallpaperBack.layoutParams = FrameLayout.LayoutParams(match, match)
    wallpaperBack.scaleType = ImageView.ScaleType.CENTER_CROP
    wallpaperBack.setLayerType(View.LAYER_TYPE_NONE, null)
    wallpaperBack.alpha = 0f
    root.addView(wallpaperBack)

    wallpaperFront = ImageView(this)
    wallpaperFront.layoutParams = FrameLayout.LayoutParams(match, match)
    wallpaperFront.scaleType = ImageView.ScaleType.CENTER_CROP
    wallpaperFront.setLayerType(View.LAYER_TYPE_NONE, null)
    root.addView(wallpaperFront)

    wallpaperCtl = WallpaperController(
        this, prefs, LauncherActivity.KEY_WP_URI,
        wallpaperFront, wallpaperBack,
        screenW, screenH,
        LauncherActivity.FOCUS_EASE,
        { showToast(it) }
    )
    // Synchronous cold-start pre-paint, so the wallpaper is in the very first
    // frame. The later loadWallpaper() is then a no-op.
    wallpaperCtl.loadSnapshotSync()

    shelf = RecyclingShelfView(this)
    val shelfLp = FrameLayout.LayoutParams(match, cellHpx)
    shelfLp.gravity = Gravity.BOTTOM
    shelfLp.setMargins(0, 0, 0, 0)
    shelf.layoutParams = shelfLp
    shelf.contentDescription = getString(R.string.cd_app_shelf)
    shelf.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    root.addView(shelf)

    // Bare digits over the wallpaper; the soft shadow keeps them legible.
    clockView = TextView(this)
    clockView.setShadowLayer(dp(6).toFloat(), 0f, dp(2).toFloat(), 0xB3000000.toInt())
    clockView.setPadding(dp(2), 0, dp(2), 0)
    clockView.includeFontPadding = false
    // Centres the day/date line under the time.
    clockView.gravity = Gravity.CENTER_HORIZONTAL
    clockView.setLineSpacing(dp(2).toFloat(), 1.0f)
    clockView.contentDescription = getString(R.string.cd_clock)
    clockView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    val clockLp = FrameLayout.LayoutParams(wrap, wrap)
    clockLp.gravity = Gravity.TOP or Gravity.START
    // Same insets as the toolbar, so the two corners mirror each other.
    clockLp.marginStart = dp(16)
    clockLp.topMargin = dp(14)
    clockView.layoutParams = clockLp
    clockView.setTextColor(Color.WHITE)
    // The day/date line renders at 0.40x via ClockFormatter.
    clockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
    clockView.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    clockView.letterSpacing = 0.01f
    root.addView(clockView)

    // Area, temperature and rain, beside the clock (on its inner side).
    weatherView = TextView(this)
    weatherView.setShadowLayer(dp(4).toFloat(), 0f, dp(1).toFloat(), 0xB3000000.toInt())
    weatherView.includeFontPadding = false
    weatherView.setTextColor(Color.WHITE)
    weatherView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    val weatherLp = FrameLayout.LayoutParams(wrap, wrap)
    weatherLp.gravity = Gravity.TOP or Gravity.LEFT
    root.addView(weatherView, weatherLp)
    val placeWeather = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        val rtl = clockView.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val x = if (rtl) clockView.left - dp(24) - weatherView.width else clockView.right + dp(24)
        weatherView.translationX = x.toFloat()
        weatherView.translationY = clockView.top.toFloat()
    }
    clockView.addOnLayoutChangeListener(placeWeather)
    weatherView.addOnLayoutChangeListener(placeWeather)

    val buttonSize = dp(28) // glyph size hint for the factories
    val buttonViewSize = dp(40)
    val buttonGap = dp(4)
    val marginTop = dp(14)
    val marginEnd = dp(16)

    // One dim backdrop shared by the settings panel and the keymap card, so the dim
    // level stays constant when moving between them. Added before the toolbar so both
    // overlays can come to the front above it. Clickable to absorb taps.
    val backdrop = View(this)
    overlayBackdrop = backdrop
    backdrop.setBackgroundColor(0x33000000) // 20% dim
    backdrop.visibility = View.GONE
    backdrop.alpha = 0f
    backdrop.isClickable = true
    root.addView(backdrop, FrameLayout.LayoutParams(match, match))

    // Top-right toolbar: [wifi] [gear]. WiFi is the most used, so it sits leftmost
    // and is where UP from the shelf lands.
    netBtn = buildNetBtn(buttonSize)
    val netLp = FrameLayout.LayoutParams(buttonViewSize, buttonViewSize)
    netLp.gravity = Gravity.TOP or Gravity.END
    netLp.topMargin = marginTop
    netLp.marginEnd = marginEnd + buttonViewSize + buttonGap
    netBtn.layoutParams = netLp
    netBtn.clipBounds = null
    netBtn.contentDescription = getString(R.string.cd_network_settings)
    root.addView(netBtn)

    val mapper = buildMapperBtn(buttonSize)
    mapperBtnView = mapper
    val mapperLp = FrameLayout.LayoutParams(buttonViewSize, buttonViewSize)
    mapperLp.gravity = Gravity.TOP or Gravity.END
    mapperLp.topMargin = marginTop
    mapperLp.marginEnd = marginEnd
    mapper.layoutParams = mapperLp
    mapper.contentDescription = getString(R.string.cd_settings)
    root.addView(mapper)

    // Above the toolbar so its scrim covers it, below the ring so the focus halo
    // still draws over drawer cells.
    drawer = AppDrawer(this)
    drawer.layoutParams = FrameLayout.LayoutParams(match, match)
    drawer.visibility = View.GONE
    drawer.contentDescription = getString(R.string.cd_app_drawer)
    drawer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    root.addView(drawer)

    // The ring box is the banner plus headroom for the focus scale-up.
    val boxW = tileWpx + dp(12)
    val boxH = bannerHpx + dp(12)
    ringLayoutW = boxW
    ringLayoutH = boxH
    cachedIcyOffset = bannerHpx / 2f // banner is centred at the top of the cell
    ringView = RingView(this, dp(LauncherActivity.RING_STROKE_DP), tileWpx, bannerHpx, tileCornerPx)
    ringView.layoutParams = FrameLayout.LayoutParams(boxW, boxH)
    ringView.visibility = View.INVISIBLE
    ringView.contentDescription = getString(R.string.cd_selection_ring)
    root.addView(ringView)

    return root
}
