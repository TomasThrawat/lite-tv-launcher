package com.launcher

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentCallbacks2
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Paint
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.ArrayMap
import android.util.ArraySet
import android.util.LruCache
import android.util.SparseArray
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.view.animation.Interpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.ExecutorService
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** The home screen: owns the shared UI state and the activity lifecycle. */
class LauncherActivity : Activity() {

    // Tile geometry, set by computeTileDims().
    @Volatile internal var tileWpx = 0
    @Volatile internal var bannerHpx = 0
    @Volatile internal var tileCornerPx = 0
    @Volatile internal var cellHpx = 0

    @Volatile internal var density = 0f
    @Volatile internal var screenW = 0
    @Volatile internal var screenH = 0
    @Volatile internal var destroyed = false
    internal val appsLoading = AtomicBoolean(false)
    internal lateinit var pm: PackageManager
    internal lateinit var prefs: SharedPreferences

    internal lateinit var shelf: RecyclingShelfView
    internal lateinit var drawer: AppDrawer
    internal var homeCount = -1
    internal lateinit var wallpaperFront: ImageView
    internal lateinit var wallpaperBack: ImageView
    internal lateinit var wallpaperCtl: WallpaperController
    internal lateinit var clockView: TextView
    internal lateinit var weatherView: TextView
    private val weather by lazy { Weather(this) }
    internal lateinit var netBtn: View
    internal var wifiConnected = false
    internal var connMgr: ConnectivityManager? = null
    internal var netCallback: ConnectivityManager.NetworkCallback? = null
    internal lateinit var ringView: RingView
    internal lateinit var root: FrameLayout
    internal var currentToast: Toast? = null
    private var backInvokedCallback: android.window.OnBackInvokedCallback? = null

    internal val uiHandler = Handler(Looper.getMainLooper())
    @Volatile internal lateinit var iconExecutor: ThreadPoolExecutor
    @Volatile internal lateinit var appExecutor: ExecutorService
    @Volatile internal lateinit var iconCache: LruCache<String, Bitmap>
    @Volatile internal lateinit var bannerCache: LruCache<String, Bitmap>
    @Volatile internal lateinit var iconDiskCache: IconDiskCache
    internal val iconInflight = ArrayMap<String, MutableList<IconTarget>>()
    internal val bannerInflight = ArrayMap<String, MutableList<IconTarget>>()

    internal val appList: MutableList<AppInfo> = ArrayList()
    internal val appByPackage = ArrayMap<String, AppInfo>()
    internal val visibleScratch = ArrayList<AppInfo>()

    private val systemEvents = SystemEvents(this)
    internal var pkgChangedWhilePaused = false
    internal val pendingIconInvalidations = ArraySet<String>()
    internal var uiPaused = false
    private var drawerWasOpenAtPause = false
    internal var keepDrawerOpenOnResume = false
    internal var pendingDrawerFocusIdx = 0
    internal var pendingDrawerRefocus = -1
    internal var pendingUninstallPkg: String? = null
    internal var pendingUninstallWasHome = false
    internal var pendingScrollIdx = -1
    private var focusRestoreListener: ViewTreeObserver.OnGlobalLayoutListener? = null

    // Scratch buffers for focus ring and overlay positioning.
    internal val ringCellLoc = IntArray(2)
    internal val ringRootLoc = IntArray(2)
    internal var rootLocCached = false
    internal val anchorMbLoc = IntArray(2)
    internal val anchorRootLoc = IntArray(2)
    internal var ringLayoutW = 0
    internal var ringLayoutH = 0
    internal var cachedIcyOffset = 0f

    internal val pkgReloadRunnable = Runnable {
        pkgChangedWhilePaused = false
        loadApps()
    }

    // Reorder context menu, built lazily.
    internal var menuOverlay: FrameLayout? = null
    internal var menuHost: ReorderHost? = null
    internal var menuHide: TextView? = null
    internal var menuUninstall: TextView? = null
    internal var menuAppInfo: TextView? = null
    internal var menuMove: TextView? = null
    internal val menuCellLoc = IntArray(2)
    internal val menuRootLoc = IntArray(2)
    internal val menuOverlayLoc = IntArray(2)

    // Remote-key shortcuts and the hidden set.
    internal val SHORTCUT_LABELS = Array(SHORTCUT_KEYCODES.size) { "" }
    internal val keyMap = SparseArray<String>()
    internal var keymapOverlay: FrameLayout? = null
    internal var keymapCard: LinearLayout? = null
    internal var keymapColumn: LinearLayout? = null
    internal var keymapSelectedRow = 0
    internal var keymapMode = KEYMAP_MODE_SLOTS
    internal var keymapPickerView: LinearLayout? = null
    internal var keymapPickerTitle: TextView? = null
    internal var keymapPickerHsv: HorizontalScrollView? = null
    internal var keymapPickerStrip: LinearLayout? = null
    internal var keymapPickerIdx = 0 // 0 is "None", 1..N are keymapPickerApps
    internal var keymapPickerLastIdx = -1
    internal var keymapPickerSlotRow = 0
    internal val keymapPickerApps: MutableList<AppInfo> = ArrayList()
    internal var keymapPickerBuiltSize = -1
    internal val hiddenApps = ArraySet<String>()
    internal var keymapHideView: LinearLayout? = null
    internal var keymapHideTitle: TextView? = null
    internal var keymapHideScroll: ScrollView? = null
    internal var keymapHideStrip: LinearLayout? = null
    internal val hideListApps: MutableList<AppInfo> = ArrayList()
    internal var keymapHideIdx = 0
    internal var keymapHideLastIdx = -1
    internal var keymapHideBuiltSize = -1
    internal var keymapRowsNeedEqualize = true
    internal var keymapHideDirty = false

    // Settings panel.
    internal var mapperBtnView: View? = null
    internal var settingsOverlay: FrameLayout? = null
    internal var settingsCard: LinearLayout? = null
    internal var settingsColumn: LinearLayout? = null
    internal var settingsSelectedRow = 0
    internal var pendingSettingsCursor = 0
    internal var keymapOpenedFromSettings = false
    internal var hideManagerSkipSlotsOnExit = false
    internal var overlayBackdrop: View? = null

    /** Hides the ring when focus leaves the shelf and drawer cells. */
    private val globalFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
        if (!destroyed && newFocus != null &&
            newFocus !is RecyclingShelfView.CellView && newFocus !is AppDrawer.DrawerCell
        ) {
            ringView.visibility = View.INVISIBLE
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)
        requestWindowFeature(Window.FEATURE_NO_TITLE)

        val dm = resources.displayMetrics
        density = dm.density
        screenW = dm.widthPixels
        screenH = dm.heightPixels
        computeTileDims()

        pm = packageManager
        initShortcutLabels()
        initCaches()
        loadKeyMap()
        loadHiddenApps()
        setContentView(buildLayout())
        hideSystemUI()
        wallpaperCtl.loadStored()
        loadApps()
        systemEvents.registerPackageReceiver()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val callback = android.window.OnBackInvokedCallback { handleBack(true) }
            backInvokedCallback = callback
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback
            )
        }
    }

    /** Closes the topmost layer. The keymap card is handled only for the predictive-back path. */
    private fun handleBack(includeKeymap: Boolean) {
        if (includeKeymap && keymapOverlay?.visibility == View.VISIBLE) {
            when (keymapMode) {
                KEYMAP_MODE_PICKER -> exitAppPicker()
                KEYMAP_MODE_HIDE -> exitHideManager()
                else -> hideKeymapOverlay()
            }
            return
        }
        if (settingsOverlay?.visibility == View.VISIBLE) {
            hideSettingsPanel()
            return
        }
        // The predictive-back path ends a shelf reorder before the drawer.
        if (includeKeymap && shelf.reorderMode) {
            shelf.exitReorderMode(false)
            return
        }
        if (drawer.visibility == View.VISIBLE) {
            if (drawer.reorderMode) drawer.exitReorderMode(false) else closeDrawer()
            return
        }
        if (shelf.reorderMode) shelf.exitReorderMode(false)
    }

    @SuppressLint("MissingSuperCall")
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        handleBack(false)
    }

    override fun onResume() {
        super.onResume()
        uiPaused = false
        hideSystemUI()
        systemEvents.startClock()
        systemEvents.registerTimeReceiver()
        weather.start()
        registerNetworkCallback()
        refreshWifiState()
        if (pkgChangedWhilePaused) {
            pkgChangedWhilePaused = false
            loadApps()
        }

        var drawerKeptOpen = false
        if (drawerWasOpenAtPause) {
            drawerWasOpenAtPause = false
            if (keepDrawerOpenOnResume && drawer.visibility == View.VISIBLE) {
                drawerKeptOpen = true
                restoreOpenDrawer()
            } else {
                pendingDrawerRefocus = -1
                pendingUninstallPkg = null
                drawer.forceHide()
                resetHomeAlpha()
                shelf.visibility = View.VISIBLE
                val visible = buildVisibleList()
                pushHomeRow(shelf, visible, effectiveHomeCount(visible.size))
            }
        }
        keepDrawerOpenOnResume = false

        if (!drawerKeptOpen) restoreShelfFocus()
        val observer = root.viewTreeObserver
        if (observer.isAlive) {
            observer.removeOnGlobalFocusChangeListener(globalFocusListener)
            observer.addOnGlobalFocusChangeListener(globalFocusListener)
        }
    }

    private fun restoreOpenDrawer() {
        val d = drawer
        d.animate().cancel()
        d.alpha = 1f
        d.translationY = 0f
        applyDrawerBlur(true)
        setHomeChromeVisible(false)
        shelf.visibility = View.INVISIBLE
        val hint = pendingDrawerFocusIdx
        d.post {
            if (d.visibility == View.VISIBLE) {
                val n = countVisible(appList)
                if (n > 0) d.requestFocusOnIndex(maxOf(0, minOf(hint, n - 1)), true)
            }
        }
    }

    private fun restoreShelfFocus() {
        val s = shelf
        val saved = prefs.getInt(KEY_SCROLL_IDX, 0)
        if (appList.isNotEmpty()) {
            s.focusedIndex = minOf(saved, s.lastIndex())
        } else {
            pendingScrollIdx = saved
        }
        removeFocusRestoreListener()
        val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                val vto = s.viewTreeObserver
                if (vto.isAlive) vto.removeOnGlobalLayoutListener(this)
                focusRestoreListener = null
                if (!destroyed && pendingScrollIdx < 0) s.requestFocusOnIndex(s.focusedIndex)
            }
        }
        focusRestoreListener = listener
        val observer = s.viewTreeObserver
        if (observer.isAlive) observer.addOnGlobalLayoutListener(listener)
    }

    private fun removeFocusRestoreListener() {
        val listener = focusRestoreListener ?: return
        val observer = shelf.viewTreeObserver
        if (observer.isAlive) observer.removeOnGlobalLayoutListener(listener)
        focusRestoreListener = null
    }

    override fun onPause() {
        super.onPause()
        uiPaused = true
        systemEvents.stopClock()
        weather.stop()
        systemEvents.unregisterTimeReceiver()
        // Persist any drawer reorder first; onResume decides whether it stays open.
        if (drawer.visibility == View.VISIBLE) {
            if (drawer.reorderMode) drawer.exitReorderMode(true)
            drawer.animate().cancel()
            drawerWasOpenAtPause = true
        }
        val observer = root.viewTreeObserver
        if (observer.isAlive) observer.removeOnGlobalFocusChangeListener(globalFocusListener)
        if (shelf.reorderMode) shelf.exitReorderMode(false)
        prefs.edit().putInt(KEY_SCROLL_IDX, shelf.focusedIndex).apply()
        removeFocusRestoreListener()
    }

    override fun onDestroy() {
        destroyed = true
        systemEvents.stopClock()
        uiHandler.removeCallbacksAndMessages(null)
        systemEvents.unregisterPackageReceiver()
        systemEvents.unregisterTimeReceiver()
        unregisterNetworkCallback()
        currentToast?.cancel()
        currentToast = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backInvokedCallback?.let { runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) } }
            backInvokedCallback = null
        }
        // Signal all shutdowns first, then wait under one shared deadline.
        runCatching { iconExecutor.shutdown() }
        runCatching { appExecutor.shutdown() }
        iconDiskCache.beginShutdown()
        wallpaperCtl.beginShutdown()
        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(300)
        awaitOrSkip(iconExecutor, deadlineNs)
        awaitOrSkip(appExecutor, deadlineNs)
        iconDiskCache.awaitShutdown(remainingMs(deadlineNs))
        wallpaperCtl.awaitShutdown(remainingMs(deadlineNs))
        runCatching { iconExecutor.shutdownNow() }
        runCatching { appExecutor.shutdownNow() }
        iconCache.evictAll()
        bannerCache.evictAll()
        iconInflight.clear()
        bannerInflight.clear()
        pendingIconInvalidations.clear()
        shelf.removeCallbacks(pkgReloadRunnable)
        wallpaperCtl.releaseBitmaps()
        super.onDestroy()
    }

    private fun awaitOrSkip(executor: ExecutorService, deadlineNs: Long) {
        val ms = remainingMs(deadlineNs)
        if (ms <= 0) return
        try {
            executor.awaitTermination(ms, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun remainingMs(deadlineNs: Long): Long =
        maxOf(0L, TimeUnit.NANOSECONDS.toMillis(deadlineNs - System.nanoTime()))

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::iconCache.isInitialized) return
        if (level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE) {
            iconCache.evictAll()
            iconInflight.clear()
            bannerCache.evictAll()
            bannerInflight.clear()
            shelf.setApps(emptyList())
            for (i in 0 until shelf.pool.size) shelf.pool[i].iconBitmap = null
            appList.clear()
            appByPackage.clear()
            uiHandler.postDelayed(pkgReloadRunnable, 1000)
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE) {
            iconCache.trimToSize(iconCache.maxSize() / 2)
            bannerCache.trimToSize(bannerCache.maxSize() / 2)
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            iconCache.trimToSize(iconCache.maxSize() * 3 / 4)
            bannerCache.trimToSize(bannerCache.maxSize() * 3 / 4)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUI()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean =
        handleTouchOutsideReorder(ev) || super.dispatchTouchEvent(ev)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        handleLauncherKey(event) ?: super.dispatchKeyEvent(event)

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        handleWallpaperPick(requestCode, resultCode, data)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == Weather.REQUEST) weather.refresh()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val dm = resources.displayMetrics
        density = dm.density
        screenW = dm.widthPixels
        screenH = dm.heightPixels
        computeTileDims()
        wallpaperCtl.onConfigurationChanged(screenW, screenH)
        rootLocCached = false
        // Labels and tiles depend on locale and density.
        for (app in appList) app.displayLabel = null
        iconCache.evictAll()
        iconInflight.clear()
        bannerCache.evictAll()
        bannerInflight.clear()
        clockView.alpha = 1f
        weatherView.alpha = 1f
        systemEvents.repaintClock()
    }

    internal fun postWifiRefresh() {
        uiHandler.post { refreshWifiState() }
    }

    private fun initShortcutLabels() {
        val ids = intArrayOf(
            R.string.key_red, R.string.key_green, R.string.key_yellow,
            R.string.key_blue, R.string.key_menu, R.string.key_subtitle
        )
        for (i in ids.indices) SHORTCUT_LABELS[i] = getString(ids[i])
    }

    internal fun dp(v: Int): Int = Math.round(v * density)

    internal companion object {
        const val ICON_DP = 80
        const val RING_STROKE_DP = 3
        const val HIDE_ROW_H_DP = 36
        const val HIDE_VISIBLE_ROWS = 6
        const val HIDE_LABEL_MAX_W_DP = 150
        const val PREFS = "bare_launcher"
        const val KEY_WP_URI = "wp_uri"
        const val KEY_SCROLL_IDX = "scroll_idx"
        const val KEY_APP_ORDER = "app_order"
        const val KEY_HOME_COUNT = "home_count"
        const val KEY_KEYMAP = "key_map"
        const val KEY_HIDDEN = "hidden_apps"
        const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val REQ_PICK_WP = 42
        const val FOCUS_SCALE = 1.06f
        const val BTN_FOCUS_SCALE = 1.04f
        const val FOCUS_DUR_MS = 150
        const val UNFOCUS_DUR_MS = 100
        const val DRAWER_ANIM_MS = 200
        const val KEYMAP_MODE_SLOTS = 0
        const val KEYMAP_MODE_PICKER = 1
        const val KEYMAP_MODE_HIDE = 2
        const val SR_HIDE_APPS = 0
        const val SR_KEYMAP = 1
        const val SR_SYSTEM = 5
        const val SR_SET_WALLPAPER = 7
        val FOCUS_EASE: Interpolator = DecelerateInterpolator(1.6f)
        val FOCUS_IN_BOUNCE: Interpolator = OvershootInterpolator(2.8f)
        val SCROLL_EASE: Interpolator = PathInterpolator(0.33f, 0f, 0.2f, 1f)
        val REORDER_EASE: Interpolator = PathInterpolator(0.25f, 0.1f, 0.2f, 1f)
        val MENU_IN: Interpolator = PathInterpolator(0.18f, 0.7f, 0.25f, 1f)
        val MENU_OUT: Interpolator = PathInterpolator(0.4f, 0f, 0.7f, 0.3f)
        val SHORTCUT_KEYCODES = intArrayOf(KeyEvent.KEYCODE_PROG_RED, KeyEvent.KEYCODE_PROG_GREEN, KeyEvent.KEYCODE_PROG_YELLOW, KeyEvent.KEYCODE_PROG_BLUE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_CAPTIONS)
        val SHORTCUT_TAGS = intArrayOf(0xFFE5484D.toInt(), 0xFF30A46C.toInt(), 0xFFF5C518.toInt(), 0xFF3E63DD.toInt(), 0, 0)
        val SHORTCUT_GLYPHS = intArrayOf(ShortcutTagView.GLYPH_DOT, ShortcutTagView.GLYPH_DOT, ShortcutTagView.GLYPH_DOT, ShortcutTagView.GLYPH_DOT, ShortcutTagView.GLYPH_HAMBURGER, ShortcutTagView.GLYPH_CC)
        val SROWS_MAIN = intArrayOf(SR_HIDE_APPS, SR_KEYMAP, SR_SET_WALLPAPER, SR_SYSTEM)
        val MENU_ROWS_FULL = intArrayOf(RecyclingShelfView.MENU_HIDE, RecyclingShelfView.MENU_UNINSTALL, RecyclingShelfView.MENU_APP_INFO, RecyclingShelfView.MENU_MOVE)
        val MENU_ROWS_INPUT = intArrayOf(RecyclingShelfView.MENU_HIDE, RecyclingShelfView.MENU_MOVE)

        val sPhFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0x33FFFFFF
        }

        fun settingsRowLabelRes(rowId: Int): Int = when (rowId) {
            SR_HIDE_APPS -> R.string.settings_row_manage_hidden
            SR_KEYMAP -> R.string.settings_row_button_shortcuts
            SR_SET_WALLPAPER -> R.string.settings_row_set_wallpaper
            else -> R.string.settings_row_system_settings
        }

        fun mainRowIndex(rowId: Int): Int = maxOf(0, SROWS_MAIN.indexOf(rowId))
    }
}
