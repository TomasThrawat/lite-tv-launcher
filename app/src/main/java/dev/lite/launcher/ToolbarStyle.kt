package dev.lite.launcher

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.view.View
import android.view.ViewOutlineProvider
import kotlin.math.max
import kotlin.math.min

/** Shared paints, glyphs and backgrounds for the toolbar pills. */
internal object ToolbarStyle {

    private val CLEAR_XFERMODE = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

    const val SYMBOL_FOCUSED = 0xFF0F0F12.toInt()
    const val SYMBOL_IDLE = Color.WHITE

    @JvmStatic
    fun applyPillStyle(v: View) {
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        v.background = null
        v.foreground = null
        v.stateListAnimator = null
        v.defaultFocusHighlightEnabled = false
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val w = view.width
                val h = view.height
                val s = min(w, h)
                val x = (w - s) / 2
                val y = (h - s) / 2
                outline.setOval(x, y, x + s, y + s)
            }
        }
        v.clipToOutline = true
        v.isSoundEffectsEnabled = true
        v.isFocusable = true
        v.isFocusableInTouchMode = true
        v.isClickable = true
    }

    private fun paint(style: Paint.Style, color: Int): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = style
        p.color = color
        return p
    }

    @JvmStatic
    fun makeBtnPaint(fill: Boolean): Paint {
        val p = paint(if (fill) Paint.Style.FILL else Paint.Style.STROKE, Color.WHITE)
        p.strokeCap = Paint.Cap.BUTT
        return p
    }

    @JvmStatic
    fun makeBtnStrokePaint(): Paint {
        val p = paint(Paint.Style.STROKE, Color.WHITE)
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        return p
    }

    @JvmStatic
    fun makeBgIdlePaint(): Paint = paint(Paint.Style.FILL, 0x66000000)

    @JvmStatic
    fun makeBgFocusPaint(): Paint = paint(Paint.Style.FILL, 0xF2F4F4F6.toInt())

    @JvmStatic
    fun makeRimPaint(density: Float): Paint {
        val p = paint(Paint.Style.STROKE, 0x33FFFFFF)
        p.strokeWidth = max(1f, density)
        return p
    }

    @JvmStatic
    fun drawGearGlyph(
        c: Canvas, cx: Float, cy: Float, r: Float,
        symbolColor: Int, plateColor: Int, paint: Paint,
    ) {
        val rBody = r * 0.42f
        val rHole = r * 0.19f
        val toothLen = r * 0.18f
        val toothW = r * 0.28f
        val cornerR = toothW * 0.5f

        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = symbolColor
        c.drawCircle(cx, cy, rBody, paint)

        for (i in 0 until 6) {
            c.save()
            c.rotate(i * 60f, cx, cy)
            c.drawRoundRect(
                cx - toothW / 2f, cy - rBody - toothLen + 1f,
                cx + toothW / 2f, cy - rBody + 1f,
                cornerR, cornerR, paint,
            )
            c.restore()
        }

        if (Color.alpha(plateColor) == 0) {
            paint.xfermode = CLEAR_XFERMODE
            c.drawCircle(cx, cy, rHole, paint)
            paint.xfermode = null
        } else {
            paint.color = plateColor
            c.drawCircle(cx, cy, rHole, paint)
        }
    }
}
