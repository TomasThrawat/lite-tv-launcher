package dev.lite.launcher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.util.SparseArray
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.widget.OverScroller
import java.util.Collections
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Horizontally scrolling, view-recycling favourites row on the home screen. */
internal class RecyclingShelfView(private val host: LauncherActivity) : ViewGroup(host), ReorderHost {

    @JvmField val pool = ArrayList<CellView>(8)
    @JvmField val attached = SparseArray<CellView>()
    private val scroller = OverScroller(host, LauncherActivity.SCROLL_EASE)
    private var velTracker: VelocityTracker? = null
    private var lastTouchX = 0f
    private var scrollPos = 0
    private var totalW = 0
    private var centerX = 0
    private var needsRefill = false
    private var touchScrolling = false
    private val cellW: Int = host.tileWpx
    private val cellH: Int = host.cellHpx
    private val sidePad: Int = host.dp(12)
    private val edgePad: Int = host.dp(48)
    private val stride: Int = cellW + sidePad * 2
    private val displayed = ArrayList<AppInfo>()

    @JvmField var focusedIndex = 0
    @JvmField var snapNextFocus = false
    @JvmField var reorderMode = false
    @JvmField var dragIndex = -1
    @JvmField var menuDismissedForMove = false
    @JvmField var moveActive = false
    @JvmField var fastNav = false
    @JvmField var rebuildingApps = false
    @JvmField var setAppsGen = 0
    @JvmField var menuSelection = MENU_MOVE

    init {
        isFocusable = false
        clipChildren = false
        layoutDirection = View.LAYOUT_DIRECTION_LTR
    }

    override fun menuSelection(): Int = menuSelection

    override fun menuAppIsInput(): Boolean =
        dragIndex >= 0 && dragIndex < displayed.size && displayed[dragIndex].tvInputId != null

    override fun onMenuHide() {
        if (!reorderMode) return
        menuSelection = MENU_HIDE
        val idx = dragIndex
        val app = displayed.getOrNull(idx)
        exitReorderMode(false)
        host.hideApp(app, false, idx)
    }

    override fun onMenuUninstall() {
        if (!reorderMode) return
        menuSelection = MENU_UNINSTALL
        val cv: CellView? = attached.get(dragIndex)
        if (cv != null) cv.triggerUninstall() else exitReorderMode(false)
    }

    override fun onMenuAppInfo() {
        if (!reorderMode) return
        menuSelection = MENU_APP_INFO
        val cv: CellView? = attached.get(dragIndex)
        if (cv != null) cv.triggerAppInfo() else exitReorderMode(false)
    }

    override fun onMenuMove() {
        if (!reorderMode) return
        menuSelection = MENU_MOVE
        host.updateMenuHighlight()
        enterActiveMove()
    }

    fun enterReorderMode(idx: Int) {
        if (reorderMode) return
        reorderMode = true
        dragIndex = idx
        menuSelection = MENU_MOVE
        menuDismissedForMove = false
        moveActive = false
        host.menuHost = this
        rebindAll()
        host.ensureMenuOverlay()
        val cv: CellView? = attached.get(idx)
        if (cv != null) host.showContextMenu(cv)
        post { host.updateRingAfterMove() }
    }

    fun exitReorderMode(persist: Boolean) {
        if (!reorderMode) return
        reorderMode = false
        dragIndex = -1
        menuDismissedForMove = false
        moveActive = false
        host.hideContextMenu()
        if (persist) host.saveOrder()
        rebindAll()
        val idx = focusedIndex
        post {
            val cv: CellView? = attached.get(idx)
            if (cv != null && cv.isAttachedToWindow && cv.width > 0) host.positionRing(cv)
        }
    }

    private fun enterActiveMove() {
        moveActive = true
        menuDismissedForMove = true
        host.hideContextMenu()
        val cv: CellView? = attached.get(dragIndex)
        if (cv != null) host.positionRing(cv)
    }

    fun swapWithNeighbour(targetIdx: Int) {
        if (targetIdx < 0 || targetIdx >= displayed.size || targetIdx == dragIndex) return
        val oldDragIdx = dragIndex
        val movedApp = displayed[oldDragIdx]
        val neighbourApp = displayed[targetIdx]
        Collections.swap(displayed, oldDragIdx, targetIdx)
        var aMaster = -1
        var bMaster = -1
        for (i in 0 until host.appList.size) {
            val a = host.appList[i]
            if (a === movedApp) aMaster = i else if (a === neighbourApp) bMaster = i
            if (aMaster >= 0 && bMaster >= 0) break
        }
        if (aMaster >= 0 && bMaster >= 0 && aMaster != bMaster) {
            Collections.swap(host.appList, aMaster, bMaster)
            host.keymapHideBuiltSize = -1
            host.keymapPickerBuiltSize = -1
            host.keymapRowsNeedEqualize = true
        }
        dragIndex = targetIdx
        focusedIndex = dragIndex
        ensureVisibleSync(dragIndex)
        rebindAll()
        val slidePx = ((oldDragIdx - targetIdx) * stride).toFloat()
        val movedCell: CellView? = attached.get(targetIdx)
        val neighbourCell: CellView? = attached.get(oldDragIdx)
        if (movedCell != null) {
            movedCell.animate().cancel()
            movedCell.translationX = slidePx
            movedCell.animate()
                .translationX(0f)
                .setDuration(140)
                .setInterpolator(LauncherActivity.REORDER_EASE)
                .setUpdateListener { if (movedCell.isAttachedToWindow) host.positionRing(movedCell) }
                .start()
        }
        if (neighbourCell != null) {
            neighbourCell.animate().cancel()
            neighbourCell.translationX = -slidePx
            neighbourCell.animate()
                .translationX(0f)
                .setDuration(140)
                .setInterpolator(LauncherActivity.REORDER_EASE)
                .setUpdateListener(null)
                .start()
        }
        if (!menuDismissedForMove) {
            menuDismissedForMove = true
            host.hideContextMenu()
        }
        host.updateRingAfterMove()
    }

    private fun rebindAll() {
        for (i in 0 until attached.size()) {
            val idx = attached.keyAt(i)
            if (idx >= 0 && idx < displayed.size) bindCell(attached.valueAt(i), idx)
        }
        val focused: CellView? = attached.get(if (reorderMode) dragIndex else focusedIndex)
        if (focused != null) {
            focused.requestFocus()
            focused.invalidate()
        }
        if (reorderMode) host.updateMenuHighlight()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        velTracker?.recycle()
        velTracker = null
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        if (w > 0) centerX = if (totalW < w) (w - totalW) / 2 else host.dp(24)
        if (changed || needsRefill) {
            needsRefill = false
            fillVisible()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(max(totalW, suggestedMinimumWidth), widthMeasureSpec),
            resolveSize(cellH, heightMeasureSpec)
        )
    }

    override fun hasOverlappingRendering(): Boolean = false

    fun setApps(apps: List<AppInfo>?) {
        val myGen = ++setAppsGen
        if (reorderMode) exitReorderMode(false)
        host.hideContextMenu()
        val keepIdx = focusedIndex
        rebuildingApps = true
        for (i in 0 until attached.size()) recycle(attached.valueAt(i))
        attached.clear()
        displayed.clear()
        if (!apps.isNullOrEmpty()) displayed.addAll(apps)
        if (displayed.isEmpty()) {
            focusedIndex = 0
            scrollPos = 0
        } else {
            focusedIndex = min(keepIdx, displayed.size - 1)
        }
        totalW = displayed.size * stride
        centerX = 0
        needsRefill = true
        requestLayout()
        for (app in displayed) host.preWarmBanner(app)
        val targetIdx = focusedIndex
        val snap = snapNextFocus
        snapNextFocus = false
        post {
            if (myGen == setAppsGen) {
                rebuildingApps = false
                requestFocusOnIndex(targetIdx, snap)
            }
        }
    }

    private fun recycle(cv: CellView) {
        cv.boundApp?.let { host.bannerInflight[it.packageName]?.remove(cv) }
        cv.iconBitmap = null
        cv.visibility = View.GONE
        pool.add(cv)
    }

    fun lastIndex(): Int = if (displayed.isEmpty()) 0 else displayed.size - 1

    fun refreshBanner(pkg: String?) {
        if (pkg == null) return
        for (i in 0 until attached.size()) {
            val cv: CellView = attached.valueAt(i) ?: continue
            val app = cv.boundApp ?: continue
            if (pkg == app.packageName) {
                cv.iconBitmap = null
                cv.invalidate()
                host.loadBannerAsync(app, cv)
            }
        }
    }

    @JvmOverloads
    fun requestFocusOnIndex(index: Int, snap: Boolean = false) {
        if (displayed.isEmpty()) return
        var idx = index
        val sz = displayed.size
        var wrapped = false
        if (snap) {
            idx = idx.coerceIn(0, sz - 1)
        } else if (idx < 0) {
            idx = sz - 1
            wrapped = true
        } else if (idx >= sz) {
            idx = 0
            wrapped = true
        }
        focusedIndex = idx
        scroller.abortAnimation()
        val bigJump = snap || wrapped
        val prevFast = fastNav
        if (bigJump) fastNav = true
        try {
            if (bigJump) ensureVisibleSync(idx) else ensureVisible(idx)
            fillVisible()
            val cv: CellView? = attached.get(idx)
            if (cv != null) {
                cv.requestFocus()
                forceRingAndLabelSync(cv)
            } else {
                val target = idx
                post {
                    fillVisible()
                    val cv2: CellView? = attached.get(target)
                    if (cv2 != null) {
                        val previous = fastNav
                        fastNav = bigJump
                        try {
                            cv2.requestFocus()
                        } finally {
                            fastNav = previous
                        }
                        forceRingAndLabelSync(cv2)
                    }
                }
            }
        } finally {
            fastNav = prevFast
        }
        if (wrapped) {
            val bounce: CellView? = attached.get(idx)
            if (bounce != null && bounce.isFocused) {
                bounce.animate().cancel()
                bounce.scaleX = 1f
                bounce.scaleY = 1f
                host.positionRing(bounce)
                bounce.animate()
                    .scaleX(LauncherActivity.FOCUS_SCALE).scaleY(LauncherActivity.FOCUS_SCALE)
                    .setDuration(LauncherActivity.FOCUS_DUR_MS.toLong())
                    .setInterpolator(LauncherActivity.FOCUS_IN_BOUNCE)
                    .setUpdateListener(bounce.focusUpdateListener)
                    .start()
            }
        }
    }

    private fun forceRingAndLabelSync(cv: CellView) {
        if (!cv.isAttachedToWindow || cv.width <= 0) return
        host.positionRing(cv)
        cv.invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) centerX = if (totalW < w) (w - totalW) / 2 else host.dp(24)
        repositionAttached()
        fillVisible()
    }

    private fun cellLeft(i: Int): Int = centerX + i * stride + sidePad - scrollPos

    private fun scrollPosMax(): Int = max(0, totalW + 2 * centerX - sidePad - width)

    private fun fillVisible() {
        val w = width
        if (w == 0 || displayed.isEmpty()) return
        if (centerX == 0) centerX = if (totalW < w) (w - totalW) / 2 else host.dp(24)
        val first = max(0, (scrollPos - centerX) / stride - BUFFER)
        val last = min(displayed.size - 1, (scrollPos + w - centerX) / stride + BUFFER)
        for (i in attached.size() - 1 downTo 0) {
            val idx = attached.keyAt(i)
            if (idx < first || idx > last) {
                recycle(attached.valueAt(i))
                attached.removeAt(i)
            }
        }
        for (i in first..last) {
            if (attached.get(i) != null) continue
            val cv = obtainCell()
            bindCell(cv, i)
            attached.put(i, cv)
        }
    }

    private fun obtainCell(): CellView {
        if (pool.isNotEmpty()) {
            val cv = pool.removeAt(pool.size - 1)
            cv.animate().cancel()
            cv.animate().setUpdateListener(null).setListener(null)
            cv.scaleX = 1f
            cv.scaleY = 1f
            cv.translationX = 0f
            cv.translationY = 0f
            cv.alpha = 1f
            cv.iconBitmap = null
            cv.boundApp = null
            cv.boundIndex = -1
            cv.visibility = View.VISIBLE
            cv.invalidate()
            return cv
        }
        val cv = CellView(context)
        addView(cv)
        return cv
    }

    private fun bindCell(cv: CellView, index: Int) {
        if (index < 0 || index >= displayed.size) return
        val app = displayed[index]
        val left = cellLeft(index)
        val top = (measuredHeight - cellH) / 2
        cv.bind(app, index)
        cv.layout(left, top, left + cellW, top + cellH)
        cv.invalidate()
    }

    private fun repositionAttached() {
        val top = (measuredHeight - cellH) / 2
        for (i in 0 until attached.size()) {
            val cv = attached.valueAt(i)
            val targetLeft = cellLeft(attached.keyAt(i))
            if (cv.width == cellW && cv.height == cellH && cv.top == top) {
                if (cv.left != targetLeft) cv.offsetLeftAndRight(targetLeft - cv.left)
            } else {
                cv.layout(targetLeft, top, targetLeft + cellW, top + cellH)
            }
        }
    }

    private fun doScrollTo(x: Int) {
        val newX = max(0, min(x, scrollPosMax()))
        if (newX == scrollPos) return
        scrollPos = newX
        repositionAttached()
        fillVisible()
        if (!reorderMode) {
            val fc: CellView? = attached.get(focusedIndex)
            if (fc != null && fc.isFocused) host.positionRing(fc)
        }
    }

    fun smoothScrollTo(x: Int) {
        val dx = max(0, min(x, scrollPosMax())) - scrollPos
        scroller.abortAnimation()
        if (dx == 0) return
        val dur = max(90, min(190, 90 + abs(dx) / 8))
        scroller.startScroll(scrollPos, 0, dx, 0, dur)
        postInvalidateOnAnimation()
    }

    private fun ensureVisible(idx: Int) {
        val left = centerX + idx * stride + sidePad
        val right = left + cellW
        if (left - edgePad < scrollPos) smoothScrollTo(max(0, left - edgePad))
        else if (right + edgePad > scrollPos + width) smoothScrollTo(right + edgePad - width)
    }

    private fun ensureVisibleSync(idx: Int) {
        val left = centerX + idx * stride + sidePad
        val right = left + cellW
        if (left - edgePad < scrollPos) doScrollTo(max(0, left - edgePad))
        else if (right + edgePad > scrollPos + width) doScrollTo(right + edgePad - width)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            doScrollTo(scroller.currX)
            postInvalidateOnAnimation()
        } else if (touchScrolling) {
            touchScrolling = false
            snapFocusToVisibleCenter()
        }
    }

    private fun snapFocusToVisibleCenter() {
        val w = width
        if (w <= 0 || displayed.isEmpty()) return
        val viewportCenterX = scrollPos + w / 2
        var bestIdx = focusedIndex
        var bestDist = Int.MAX_VALUE
        for (i in 0 until attached.size()) {
            val idx = attached.keyAt(i)
            val dist = abs(centerX + idx * stride + sidePad + cellW / 2 - viewportCenterX)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = idx
            }
        }
        if (bestIdx != focusedIndex) {
            requestFocusOnIndex(bestIdx)
            return
        }
        val cv: CellView? = attached.get(bestIdx)
        if (cv == null || !cv.isAttachedToWindow || cv.width <= 0) {
            requestFocusOnIndex(bestIdx)
            return
        }
        if (!cv.isFocused) cv.requestFocus()
        host.positionRing(cv)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val tracker = velTracker ?: VelocityTracker.obtain().also { velTracker = it }
        tracker.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.abortAnimation()
                lastTouchX = ev.x
                touchScrolling = true
                host.ringView?.visibility = View.INVISIBLE
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = lastTouchX - ev.x
                lastTouchX = ev.x
                doScrollTo(scrollPos + dx.toInt())
            }
            MotionEvent.ACTION_UP -> {
                tracker.computeCurrentVelocity(1000)
                val vx = tracker.xVelocity.toInt()
                scroller.fling(scrollPos, 0, -vx, 0, 0, scrollPosMax(), 0, 0)
                tracker.recycle()
                velTracker = null
                if (scroller.isFinished) {
                    touchScrolling = false
                    snapFocusToVisibleCenter()
                } else {
                    postInvalidateOnAnimation()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                scroller.abortAnimation()
                tracker.recycle()
                velTracker = null
                touchScrolling = false
                snapFocusToVisibleCenter()
            }
        }
        return true
    }

    inner class CellView(ctx: Context) : View(ctx), IconTarget {
        @JvmField var iconBitmap: Bitmap? = null
        @JvmField var boundApp: AppInfo? = null
        @JvmField var boundIndex = 0
        private var centerKeyDownAt = 0L
        private var longPressArmed = false
        private var longPressFired = false
        private var suppressCenterUntilUp = false
        private val bannerW: Int = host.tileWpx
        private val bannerH: Int = host.bannerHpx
        private val bannerCorner: Float = host.tileCornerPx.toFloat()
        private val phStroke: Float = host.dp(1).toFloat()
        private val labelMaxWInset: Float = host.dp(6).toFloat()
        private val icyOffset: Float = bannerH / 2f
        private val phRect = RectF()
        private var labelStr = ""
        private val phRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0x55FFFFFF
            strokeWidth = phStroke
        }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = host.dp(11).toFloat()
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            setShadowLayer(host.dp(4).toFloat(), 0f, host.dp(1).toFloat(), 0xCC000000.toInt())
            letterSpacing = 0.02f
            isFakeBoldText = true
        }
        private val labelTp = TextPaint(labelPaint)

        @JvmField val focusUpdateListener = android.animation.ValueAnimator.AnimatorUpdateListener {
            if (isFocused && isAttachedToWindow) host.positionRing(this@CellView)
        }

        init {
            isFocusable = true
            isFocusableInTouchMode = true
            isClickable = true
            setWillNotDraw(false)
            defaultFocusHighlightEnabled = false
            background = null
            foreground = null
            stateListAnimator = null
            isSoundEffectsEnabled = true
            setOnClickListener { v ->
                val app = boundApp
                if (app != null && !reorderMode) host.launchApp(app, v)
            }
            setOnLongClickListener {
                if (boundApp != null && !reorderMode) enterReorderMode(boundIndex)
                true
            }
            setOnFocusChangeListener { _, focused -> onCellFocus(focused) }
            setOnKeyListener { _, kc, ev -> onCellKey(kc, ev) }
        }

        private fun onCellFocus(f: Boolean) {
            if (rebuildingApps) return
            if (!reorderMode) {
                animate().cancel()
                if (fastNav) {
                    scaleX = if (f) LauncherActivity.FOCUS_SCALE else 1f
                    scaleY = if (f) LauncherActivity.FOCUS_SCALE else 1f
                    if (f && isAttachedToWindow && width > 0) host.positionRing(this)
                } else if (f) {
                    animate().scaleX(LauncherActivity.FOCUS_SCALE).scaleY(LauncherActivity.FOCUS_SCALE)
                        .setDuration(LauncherActivity.FOCUS_DUR_MS.toLong())
                        .setInterpolator(LauncherActivity.FOCUS_IN_BOUNCE)
                        .setUpdateListener(focusUpdateListener)
                        .start()
                } else {
                    animate().scaleX(1f).scaleY(1f)
                        .setDuration(LauncherActivity.UNFOCUS_DUR_MS.toLong())
                        .setInterpolator(LauncherActivity.FOCUS_EASE)
                        .setUpdateListener(null)
                        .start()
                }
            }
            invalidate()
            if (f) {
                focusedIndex = boundIndex
                if (!reorderMode) {
                    if (isAttachedToWindow && width > 0) host.positionRing(this)
                    if (!fastNav) ensureVisible(boundIndex)
                }
            }
        }

        private fun onCellKey(kc: Int, ev: KeyEvent): Boolean {
            val isCenterKey = kc == KeyEvent.KEYCODE_DPAD_CENTER ||
                kc == KeyEvent.KEYCODE_ENTER ||
                kc == KeyEvent.KEYCODE_BUTTON_A
            if (reorderMode) return onReorderKey(kc, ev, isCenterKey)
            if (isCenterKey) {
                if (ev.action == KeyEvent.ACTION_DOWN) {
                    if (ev.repeatCount == 0) {
                        centerKeyDownAt = System.currentTimeMillis()
                        longPressArmed = true
                        longPressFired = false
                    } else if (longPressArmed && !longPressFired) {
                        val held = System.currentTimeMillis() - centerKeyDownAt
                        if (held >= 600 && boundApp != null && !reorderMode) {
                            longPressFired = true
                            longPressArmed = false
                            centerKeyDownAt = 0
                            suppressCenterUntilUp = true
                            enterReorderMode(boundIndex)
                        }
                    }
                    return true
                }
                if (ev.action == KeyEvent.ACTION_UP) {
                    val wasArmed = longPressArmed
                    longPressArmed = false
                    longPressFired = false
                    centerKeyDownAt = 0
                    if (wasArmed && !reorderMode) {
                        playSoundEffect(SoundEffectConstants.CLICK)
                        performClick()
                    }
                    return true
                }
                return false
            }
            if (ev.action != KeyEvent.ACTION_DOWN) return false
            return when (kc) {
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    requestFocusOnIndex(boundIndex - 1, ev.repeatCount > 0)
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    requestFocusOnIndex(boundIndex + 1, ev.repeatCount > 0)
                    true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    host.netBtn?.requestFocus()
                    true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    host.openDrawer()
                    true
                }
                else -> false
            }
        }

        private fun onReorderKey(kc: Int, ev: KeyEvent, isCenterKey: Boolean): Boolean {
            if (isCenterKey && ev.action == KeyEvent.ACTION_UP) {
                suppressCenterUntilUp = false
                return true
            }
            if (isCenterKey && suppressCenterUntilUp) return true
            if (ev.action != KeyEvent.ACTION_DOWN) return false
            if (moveActive) {
                when (kc) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> swapWithNeighbour(dragIndex - 1)
                    KeyEvent.KEYCODE_DPAD_RIGHT -> swapWithNeighbour(dragIndex + 1)
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BACK -> exitReorderMode(true)
                }
                return true
            }
            when (kc) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {}
                KeyEvent.KEYCODE_DPAD_UP -> {
                    menuSelection = host.menuNavSel(menuSelection, -1)
                    host.updateMenuHighlight()
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    menuSelection = host.menuNavSel(menuSelection, 1)
                    host.updateMenuHighlight()
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A ->
                    when (menuSelection) {
                        MENU_UNINSTALL -> triggerUninstall()
                        MENU_APP_INFO -> triggerAppInfo()
                        MENU_HIDE -> onMenuHide()
                        else -> enterActiveMove()
                    }
                KeyEvent.KEYCODE_BACK -> exitReorderMode(false)
                else -> return false
            }
            return true
        }

        fun triggerUninstall() {
            val app = boundApp ?: return
            if (app.tvInputId != null) {
                exitReorderMode(false)
                return
            }
            val pkgUri = Uri.fromParts("package", app.packageName, null)
            exitReorderMode(false)
            val primary = Intent(Intent.ACTION_DELETE, pkgUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(primary)) {
                armHomeUninstall(app)
                return
            }
            @Suppress("DEPRECATION")
            val fallback = Intent(Intent.ACTION_UNINSTALL_PACKAGE, pkgUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (tryStart(fallback)) {
                armHomeUninstall(app)
                return
            }
            host.showToast(host.getString(R.string.toast_cannot_uninstall, app.label))
        }

        private fun armHomeUninstall(app: AppInfo) {
            host.pendingUninstallPkg = app.packageName
            host.pendingUninstallWasHome = true
            host.pendingDrawerRefocus = -1
        }

        fun triggerAppInfo() {
            val app = boundApp ?: return
            if (app.tvInputId != null) {
                exitReorderMode(false)
                return
            }
            exitReorderMode(false)
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", app.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!tryStart(intent)) host.showToast(host.getString(R.string.toast_no_app_info))
        }

        private fun tryStart(intent: Intent): Boolean = try {
            if (intent.resolveActivity(host.pm) == null) {
                false
            } else {
                host.startActivity(intent)
                true
            }
        } catch (ignored: Exception) {
            false
        }

        override fun onDraw(canvas: Canvas) {
            val w = width
            if (w <= 0 || height <= 0) return
            val cx = w / 2f
            if (reorderMode && boundIndex != dragIndex) {
                iconPaint.alpha = 102
                drawIcon(canvas, cx, icyOffset)
                iconPaint.alpha = 255
            } else {
                drawIcon(canvas, cx, icyOffset)
            }
        }

        private fun drawIcon(canvas: Canvas, cx: Float, icy: Float) {
            val bmp = iconBitmap
            if (bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, cx - bmp.width / 2f, icy - bmp.height / 2f, iconPaint)
                return
            }
            val hw = bannerW / 2f
            val hh = bannerH / 2f
            phRect.set(cx - hw, icy - hh, cx + hw, icy + hh)
            canvas.drawRoundRect(phRect, bannerCorner, bannerCorner, LauncherActivity.sPhFill)
            val inset = phStroke / 2f
            phRect.set(cx - hw + inset, icy - hh + inset, cx + hw - inset, icy + hh - inset)
            canvas.drawRoundRect(phRect, bannerCorner, bannerCorner, phRing)
        }

        override fun setIconBitmap(bmp: Bitmap?) {
            iconBitmap = bmp
            invalidate()
        }

        override fun iconTargetPackage(): String? = boundApp?.packageName

        override fun iconTargetVisible(): Boolean = visibility == View.VISIBLE

        fun bind(app: AppInfo, index: Int) {
            val labelChanged = app.label != labelStr
            boundApp = app
            boundIndex = index
            labelStr = app.label
            contentDescription = app.label
            if (labelChanged && app.displayLabel == null) {
                val maxW = bannerW - labelMaxWInset
                app.displayLabel = if (labelPaint.measureText(labelStr) > maxW) {
                    TextUtils.ellipsize(labelStr, labelTp, maxW, TextUtils.TruncateAt.END).toString()
                } else {
                    labelStr
                }
            }
            val cached = host.bannerCache?.get(app.packageName)
            if (cached != null) {
                if (cached !== iconBitmap) {
                    iconBitmap = cached
                    invalidate()
                }
            } else {
                if (iconBitmap != null) {
                    iconBitmap = null
                    invalidate()
                }
                host.loadBannerAsync(app, this)
            }
        }
    }

    companion object {
        private const val BUFFER = 4
        const val MENU_UNINSTALL = 0
        const val MENU_APP_INFO = 1
        const val MENU_MOVE = 2
        const val MENU_HIDE = 3
    }
}
