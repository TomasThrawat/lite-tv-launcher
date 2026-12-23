package dev.lite.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Pull-down grid of every app: the home row on top, a divider, then the rest. */
internal class AppDrawer(private val host: LauncherActivity) : ViewGroup(host), ReorderHost {

    private val pool = ArrayList<DrawerCell>(HomeDrawerModel.COLS * 4)
    private val attached = SparseArray<DrawerCell>()
    private val scroller = OverScroller(host, LauncherActivity.SCROLL_EASE)
    private var velTracker: VelocityTracker? = null
    private var lastTouchY = 0f
    private var touchScrolling = false
    private val displayed = ArrayList<AppInfo>()
    private val cellW: Int = host.tileWpx
    private val cellH: Int = host.cellHpx
    private val sidePad: Int = host.dp(12)
    private val stride: Int = cellW + sidePad * 2
    private val rowGap: Int = host.dp(14)
    private val rowStride: Int = cellH + rowGap
    private val topPad: Int = host.dp(28)
    private val bottomPad: Int = host.dp(28)
    private var gridLeft = 0
    private var scrollPos = 0
    private var contentH = 0
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    @JvmField var focusedIndex = 0
    @JvmField var reorderMode = false
    @JvmField var moveActive = false
    @JvmField var closing = false
    @JvmField var dragIndex = -1
    @JvmField var menuSelection = RecyclingShelfView.MENU_MOVE
    @JvmField var fastNav = false
    @JvmField var rebuildingApps = false
    @JvmField var setAppsGen = 0

    init {
        setBackgroundColor(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0x7326262B else 0xE61E1E22.toInt()
        )
        isFocusable = false
        isClickable = true
        clipChildren = false
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setWillNotDraw(false)
        dividerPaint.style = Paint.Style.STROKE
        dividerPaint.color = 0x40FFFFFF
        dividerPaint.strokeWidth = max(1f, host.density * 1.5f)
    }

    private fun hc(): Int = host.effectiveHomeCount(displayed.size)

    private fun dragApp(): AppInfo? = displayed.getOrNull(dragIndex)

    override fun menuSelection(): Int = menuSelection

    override fun menuAppIsInput(): Boolean = dragApp()?.tvInputId != null

    override fun onMenuHide() {
        if (!reorderMode) return
        menuSelection = RecyclingShelfView.MENU_HIDE
        triggerHide()
    }

    override fun onMenuUninstall() {
        if (!reorderMode) return
        menuSelection = RecyclingShelfView.MENU_UNINSTALL
        triggerUninstall()
    }

    override fun onMenuAppInfo() {
        if (!reorderMode) return
        menuSelection = RecyclingShelfView.MENU_APP_INFO
        triggerAppInfo()
    }

    override fun onMenuMove() {
        if (!reorderMode) return
        menuSelection = RecyclingShelfView.MENU_MOVE
        enterActiveMove()
    }

    fun setApps(apps: List<AppInfo>?, hcIgnored: Int) {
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
        recomputeContentHeight()
        requestLayout()
        if (visibility == View.VISIBLE && displayed.isNotEmpty()) {
            val fi = focusedIndex
            post {
                if (myGen == setAppsGen) {
                    rebuildingApps = false
                    if (visibility == View.VISIBLE) requestFocusOnIndex(fi, true)
                }
            }
        } else {
            rebuildingApps = false
        }
    }

    private fun recycle(cv: DrawerCell) {
        cv.boundApp?.let { host.bannerInflight[it.packageName]?.remove(cv) }
        cv.iconBitmap = null
        cv.visibility = View.GONE
        pool.add(cv)
    }

    private fun recomputeContentHeight() {
        val rows = HomeDrawerModel.rowCount(displayed.size, hc())
        contentH = topPad + blockHeight(rows) + bottomPad
    }

    private fun blockHeight(rows: Int): Int =
        if (rows <= 0) 0 else rows * cellH + (rows - 1) * rowGap

    private fun firstRowTop(): Int {
        val bh = blockHeight(HomeDrawerModel.rowCount(displayed.size, hc()))
        val vh = height
        return if (vh > 0 && topPad + bh + bottomPad <= vh) max(topPad, (vh - bh) / 2) else topPad
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(suggestedMinimumHeight, heightMeasureSpec)
        )
    }

    private fun updateGridLeft(w: Int) {
        if (w > 0) gridLeft = max(host.dp(24), (w - HomeDrawerModel.COLS * stride) / 2)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        updateGridLeft(r - l)
        scrollPos = clampScroll(scrollPos)
        fillVisible()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateGridLeft(w)
        recomputeContentHeight()
        repositionAttached()
        fillVisible()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        velTracker?.recycle()
        velTracker = null
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val hc = hc()
        if (hc <= 0 || displayed.size <= hc) return
        val y = firstRowTop() + (host.bannerHpx + cellH + rowGap) / 2f - scrollPos
        if (y < 0 || y > height) return
        val left = (gridLeft + sidePad).toFloat()
        val right = (gridLeft + HomeDrawerModel.COLS * stride - sidePad).toFloat()
        canvas.drawLine(left, y, right, y, dividerPaint)
    }

    private fun rowLeftPad(row: Int, len: Int): Int {
        if (hc() > 0 && row == 0) {
            val w = if (width > 0) width else host.screenW
            return max(host.dp(24), (w - len * stride) / 2)
        }
        return gridLeft
    }

    private fun cellLeft(index: Int): Int {
        val hc = hc()
        val row = HomeDrawerModel.rowOf(index, hc)
        val col = HomeDrawerModel.colOf(index, hc)
        val len = HomeDrawerModel.rowLength(row, displayed.size, hc)
        return rowLeftPad(row, len) + col * stride + sidePad
    }

    private fun cellTop(index: Int): Int =
        firstRowTop() + HomeDrawerModel.rowOf(index, hc()) * rowStride - scrollPos

    private fun scrollPosMax(): Int = max(0, contentH - height)

    private fun clampScroll(y: Int): Int = max(0, min(y, scrollPosMax()))

    private fun fillVisible() {
        val h = height
        if (h == 0 || displayed.isEmpty()) return
        val hc = hc()
        val size = displayed.size
        val rows = HomeDrawerModel.rowCount(size, hc)
        val base = firstRowTop()
        val firstRow = max(0, (scrollPos - base) / rowStride - BUFFER_ROWS)
        val lastRow = min(rows - 1, (scrollPos + h - base) / rowStride + BUFFER_ROWS)
        for (i in attached.size() - 1 downTo 0) {
            val idx = attached.keyAt(i)
            val row = HomeDrawerModel.rowOf(idx, hc)
            if (idx >= size || row < firstRow || row > lastRow) {
                recycle(attached.valueAt(i))
                attached.removeAt(i)
            }
        }
        for (row in firstRow..lastRow) {
            val len = HomeDrawerModel.rowLength(row, size, hc)
            for (col in 0 until len) {
                val idx = HomeDrawerModel.indexAt(row, col, size, hc)
                if (idx < 0 || attached.get(idx) != null) continue
                val cv = obtainCell()
                bindCell(cv, idx)
                attached.put(idx, cv)
            }
        }
    }

    private fun obtainCell(): DrawerCell {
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
        val cv = DrawerCell(context)
        addView(cv)
        return cv
    }

    private fun bindCell(cv: DrawerCell, index: Int) {
        if (index < 0 || index >= displayed.size) return
        val app = displayed[index]
        val left = cellLeft(index)
        val top = cellTop(index)
        cv.bind(app, index)
        cv.layout(left, top, left + cellW, top + cellH)
        cv.invalidate()
    }

    private fun repositionAttached() {
        for (i in 0 until attached.size()) {
            val idx = attached.keyAt(i)
            val cv = attached.valueAt(i)
            val left = cellLeft(idx)
            val top = cellTop(idx)
            if (cv.width == cellW && cv.height == cellH) {
                if (left != cv.left) cv.offsetLeftAndRight(left - cv.left)
                if (top != cv.top) cv.offsetTopAndBottom(top - cv.top)
            } else {
                cv.layout(left, top, left + cellW, top + cellH)
            }
        }
    }

    private fun rebindAttached() {
        for (i in 0 until attached.size()) {
            val idx = attached.keyAt(i)
            if (idx >= 0 && idx < displayed.size) bindCell(attached.valueAt(i), idx)
        }
    }

    fun refreshBanner(pkg: String?) {
        if (pkg == null) return
        for (i in 0 until attached.size()) {
            val cv: DrawerCell = attached.valueAt(i) ?: continue
            val app = cv.boundApp ?: continue
            if (pkg == app.packageName) {
                cv.iconBitmap = null
                cv.invalidate()
                host.loadBannerAsync(app, cv)
            }
        }
    }

    private fun positionRingOnFocused() {
        val fc: DrawerCell? = attached.get(focusedIndex)
        if (fc != null && fc.isFocused) host.positionRing(fc)
    }

    private fun doScrollTo(y: Int) {
        val newY = clampScroll(y)
        if (newY == scrollPos) return
        scrollPos = newY
        repositionAttached()
        fillVisible()
        invalidate()
        if (!reorderMode) positionRingOnFocused()
    }

    private fun smoothScrollTo(y: Int) {
        val dy = clampScroll(y) - scrollPos
        scroller.abortAnimation()
        if (dy == 0) return
        val dur = max(120, min(260, 120 + abs(dy) / 8))
        scroller.startScroll(0, scrollPos, 0, dy, dur)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            doScrollTo(scroller.currY)
            postInvalidateOnAnimation()
        } else if (touchScrolling) {
            touchScrolling = false
        }
    }

    private fun ensureVisible(index: Int, snap: Boolean) {
        val viewH = height
        if (viewH <= 0) return
        val top = firstRowTop() + HomeDrawerModel.rowOf(index, hc()) * rowStride
        val bottom = top + cellH
        val pad = rowStride
        var target = scrollPos
        if (top - pad < scrollPos) target = top - pad
        else if (bottom + pad > scrollPos + viewH) target = bottom + pad - viewH
        target = clampScroll(target)
        if (snap) {
            if (target != scrollPos) doScrollTo(target)
        } else {
            smoothScrollTo(target)
        }
    }

    @JvmOverloads
    fun requestFocusOnIndex(index: Int, snap: Boolean = false) {
        if (displayed.isEmpty()) return
        val idx = index.coerceIn(0, displayed.size - 1)
        focusedIndex = idx
        scroller.abortAnimation()
        val prevFast = fastNav
        fastNav = snap
        try {
            ensureVisible(idx, snap)
            fillVisible()
            val cv: DrawerCell? = attached.get(idx)
            if (cv != null) {
                cv.requestFocus()
            } else {
                post {
                    fillVisible()
                    val cv2: DrawerCell? = attached.get(idx)
                    if (cv2 != null) {
                        val previous = fastNav
                        fastNav = snap
                        try {
                            cv2.requestFocus()
                        } finally {
                            fastNav = previous
                        }
                    }
                }
            }
        } finally {
            fastNav = prevFast
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val tracker = velTracker ?: VelocityTracker.obtain().also { velTracker = it }
        tracker.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.abortAnimation()
                lastTouchY = ev.y
                touchScrolling = true
                host.ringView?.visibility = View.INVISIBLE
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = lastTouchY - ev.y
                lastTouchY = ev.y
                doScrollTo(scrollPos + dy.toInt())
            }
            MotionEvent.ACTION_UP -> {
                tracker.computeCurrentVelocity(1000)
                val vy = tracker.yVelocity.toInt()
                scroller.fling(0, scrollPos, 0, -vy, 0, 0, 0, scrollPosMax())
                tracker.recycle()
                velTracker = null
                postInvalidateOnAnimation()
            }
            MotionEvent.ACTION_CANCEL -> {
                scroller.abortAnimation()
                tracker.recycle()
                velTracker = null
                touchScrolling = false
            }
        }
        return true
    }

    fun open(focusIdx: Int) {
        closing = false
        setLayerType(View.LAYER_TYPE_NONE, null)
        visibility = View.VISIBLE
        alpha = 0f
        val h = if (height > 0) height else host.screenH
        translationY = h * 0.06f
        animate().cancel()
        animate().alpha(1f).translationY(0f)
            .setDuration(LauncherActivity.DRAWER_ANIM_MS.toLong())
            .setInterpolator(LauncherActivity.SCROLL_EASE)
            .withLayer()
            .setUpdateListener { positionRingOnFocused() }
            .start()
        post { requestFocusOnIndex(focusIdx, true) }
    }

    fun close(after: Runnable?) {
        closing = true
        animate().cancel()
        host.ringView?.visibility = View.INVISIBLE
        val h = if (height > 0) height else host.screenH
        animate().alpha(0f).translationY(h * 0.06f)
            .setDuration(LauncherActivity.DRAWER_ANIM_MS.toLong())
            .setInterpolator(LauncherActivity.SCROLL_EASE)
            .setUpdateListener(null)
            .withLayer()
            .withEndAction {
                visibility = View.GONE
                translationY = 0f
                alpha = 1f
                setLayerType(View.LAYER_TYPE_NONE, null)
                closing = false
                after?.run()
            }
            .start()
    }

    fun forceHide() {
        closing = false
        if (reorderMode) exitReorderMode(false)
        animate().cancel()
        setLayerType(View.LAYER_TYPE_NONE, null)
        visibility = View.GONE
        translationY = 0f
        alpha = 1f
        host.applyDrawerBlur(false)
        host.setHomeChromeVisible(true)
        host.ringView?.visibility = View.INVISIBLE
    }

    fun enterReorderMode(idx: Int) {
        if (reorderMode || idx < 0 || idx >= displayed.size) return
        reorderMode = true
        moveActive = false
        dragIndex = idx
        focusedIndex = idx
        menuSelection = RecyclingShelfView.MENU_MOVE
        host.menuHost = this
        host.ensureMenuOverlay()
        rebindAttached()
        val cv: DrawerCell? = attached.get(idx)
        if (cv != null) host.showContextMenu(cv)
        post {
            val c: DrawerCell? = attached.get(dragIndex)
            if (c != null) host.positionRing(c)
        }
    }

    private fun enterActiveMove() {
        moveActive = true
        host.hideContextMenu()
        val cv: DrawerCell? = attached.get(dragIndex)
        if (cv != null) host.positionRing(cv)
    }

    fun exitReorderMode(persist: Boolean) {
        if (!reorderMode) return
        reorderMode = false
        moveActive = false
        val idx = dragIndex
        dragIndex = -1
        host.hideContextMenu()
        if (persist) {
            host.saveOrder()
            host.saveHomeCount()
        }
        rebindAttached()
        val f = min(max(0, idx), max(0, displayed.size - 1))
        focusedIndex = f
        post {
            if (visibility == View.VISIBLE) {
                val cv: DrawerCell? = attached.get(f)
                if (cv != null && cv.isAttachedToWindow && cv.width > 0) {
                    cv.requestFocus()
                    host.positionRing(cv)
                }
            }
        }
    }

    private fun applyMove(result: HomeDrawerModel.MoveResult) {
        val size = displayed.size
        var newHc = HomeDrawerModel.clampHomeCount(result.homeCount, size)
        if (size >= 1 && newHc < 1) newHc = 1
        host.homeCount = newHc
        host.rebuildAppListFromVisible(displayed)
        host.saveOrder()
        host.saveHomeCount()
        dragIndex = result.index
        focusedIndex = result.index
        recomputeContentHeight()
        ensureVisible(result.index, true)
        rebindAttached()
        repositionAttached()
        fillVisible()
        for (i in 0 until attached.size()) {
            val c = attached.valueAt(i)
            if (c.translationX != 0f || c.translationY != 0f) {
                c.animate().cancel()
                c.translationX = 0f
                c.translationY = 0f
            }
        }
        val cv: DrawerCell? = attached.get(dragIndex)
        if (cv != null) {
            cv.requestFocus()
            cv.invalidate()
            host.positionRing(cv)
        }
    }

    private fun moveDir(kc: Int) {
        val hc = hc()
        applyMove(
            when (kc) {
                KeyEvent.KEYCODE_DPAD_LEFT -> HomeDrawerModel.moveLeft(displayed, dragIndex, hc)
                KeyEvent.KEYCODE_DPAD_RIGHT -> HomeDrawerModel.moveRight(displayed, dragIndex, hc)
                KeyEvent.KEYCODE_DPAD_UP -> HomeDrawerModel.moveUp(displayed, dragIndex, hc)
                KeyEvent.KEYCODE_DPAD_DOWN -> HomeDrawerModel.moveDown(displayed, dragIndex, hc)
                else -> return
            }
        )
    }

    fun triggerUninstall() {
        val app = dragApp()
        val idx = dragIndex
        val wasHome = idx >= 0 && idx < hc()
        exitReorderMode(false)
        if (app == null) return
        host.pendingDrawerFocusIdx = max(0, idx)
        val launched = host.doUninstall(app)
        host.keepDrawerOpenOnResume = launched
        if (launched) {
            host.pendingDrawerRefocus = max(0, idx)
            host.pendingUninstallPkg = app.packageName
            host.pendingUninstallWasHome = wasHome
        }
    }

    fun triggerHide() {
        val idx = dragIndex
        val app = dragApp()
        exitReorderMode(false)
        host.hideApp(app, true, idx)
    }

    fun triggerAppInfo() {
        val app = dragApp()
        val idx = dragIndex
        exitReorderMode(false)
        if (app == null) return
        host.pendingDrawerFocusIdx = max(0, idx)
        host.keepDrawerOpenOnResume = host.doAppInfo(app)
    }

    inner class DrawerCell(ctx: Context) : View(ctx), IconTarget {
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
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            setShadowLayer(host.dp(4).toFloat(), 0f, host.dp(1).toFloat(), 0xCC000000.toInt())
            letterSpacing = 0.02f
            isFakeBoldText = true
        }
        private val labelTp = TextPaint(labelPaint)

        private val focusUpdateListener = android.animation.ValueAnimator.AnimatorUpdateListener {
            if (isFocused && isAttachedToWindow) host.positionRing(this@DrawerCell)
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
            if (!reorderMode || moveActive) {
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
                    if (!fastNav) ensureVisible(boundIndex, false)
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
            if (closing) return true
            val held = ev.repeatCount > 0
            val size = displayed.size
            val hc = hc()
            when (kc) {
                KeyEvent.KEYCODE_DPAD_LEFT ->
                    requestFocusOnIndex(HomeDrawerModel.navLeft(boundIndex, size, hc), held)
                KeyEvent.KEYCODE_DPAD_RIGHT ->
                    requestFocusOnIndex(HomeDrawerModel.navRight(boundIndex, size, hc), held)
                KeyEvent.KEYCODE_DPAD_DOWN ->
                    requestFocusOnIndex(HomeDrawerModel.navDown(boundIndex, size, hc), held)
                KeyEvent.KEYCODE_DPAD_UP -> {
                    val up = HomeDrawerModel.navUp(boundIndex, size, hc)
                    if (up == HomeDrawerModel.CLOSE_DRAWER) host.closeDrawer()
                    else requestFocusOnIndex(up, held)
                }
                KeyEvent.KEYCODE_BACK -> host.closeDrawer()
                else -> return false
            }
            return true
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
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> moveDir(kc)
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BACK -> exitReorderMode(true)
                    else -> return false
                }
                return true
            }
            when (kc) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    menuSelection = host.menuNavSel(menuSelection, -1)
                    host.updateMenuHighlight()
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    menuSelection = host.menuNavSel(menuSelection, 1)
                    host.updateMenuHighlight()
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {}
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A ->
                    when (menuSelection) {
                        RecyclingShelfView.MENU_UNINSTALL -> triggerUninstall()
                        RecyclingShelfView.MENU_APP_INFO -> triggerAppInfo()
                        RecyclingShelfView.MENU_HIDE -> triggerHide()
                        else -> enterActiveMove()
                    }
                KeyEvent.KEYCODE_BACK -> exitReorderMode(false)
                else -> return false
            }
            return true
        }

        override fun setIconBitmap(bmp: Bitmap?) {
            iconBitmap = bmp
            invalidate()
        }

        override fun iconTargetPackage(): String? = boundApp?.packageName

        override fun iconTargetVisible(): Boolean = visibility == View.VISIBLE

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

    private companion object {
        const val BUFFER_ROWS = 2
    }
}
