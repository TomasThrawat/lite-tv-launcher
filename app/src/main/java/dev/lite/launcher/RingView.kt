package dev.lite.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/**
 * Single-stroke rounded-rect selection halo around the focused icon. The inner
 * edge of the stroke sits on the tile edge; position is driven by the activity.
 */
internal class RingView(
    ctx: Context,
    strokePx: Int,
    tileWpx: Int,
    tileHpx: Int,
    cornerPx: Int
) : View(ctx) {

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val tileW = tileWpx.toFloat()
    private val tileH = tileHpx.toFloat()
    private val tileCorner = cornerPx.toFloat()
    private var halfW = 0f
    private var halfH = 0f
    private var cornerR = 0f

    init {
        ring.style = Paint.Style.STROKE
        ring.color = Color.WHITE
        ring.strokeWidth = strokePx.toFloat()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val hs = ring.strokeWidth / 2f
        halfW = tileW / 2f + hs
        halfH = tileH / 2f + hs
        cornerR = tileCorner + hs
    }

    override fun onDraw(canvas: Canvas) {
        if (halfW <= 0 || halfH <= 0) return
        val cx = width / 2f
        val cy = height / 2f
        rect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        canvas.drawRoundRect(rect, cornerR, cornerR, ring)
    }
}
