package dev.lite.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Row indicator for the keymap card: a colour disc, a menu (hamburger) glyph or a "CC" badge.
 * The monochrome glyphs turn near-black on the selected row's white pill.
 */
internal class ShortcutTagView(
    context: Context,
    private val kind: Int,
    private val color: Int
) : View(context) {
    private var selectedState = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ccBounds = Rect()

    fun setSelectedState(selected: Boolean) {
        if (selected != selectedState) {
            selectedState = selected
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val cx = w / 2f
        val cy = h / 2f
        val glyphColor = if (selectedState) 0xFF111114.toInt() else 0xCCFFFFFF.toInt()

        when (kind) {
            GLYPH_DOT -> {
                paint.style = Paint.Style.FILL
                paint.color = color
                canvas.drawCircle(cx, cy, min(cx, cy) * 0.64f, paint)
            }
            GLYPH_HAMBURGER -> {
                paint.style = Paint.Style.STROKE
                paint.color = glyphColor
                paint.strokeWidth = max(1f, w * 0.13f)
                paint.strokeCap = Paint.Cap.ROUND
                val inset = w * 0.18f
                val spacing = h * 0.22f
                canvas.drawLine(inset, cy - spacing, w - inset, cy - spacing, paint)
                canvas.drawLine(inset, cy, w - inset, cy, paint)
                canvas.drawLine(inset, cy + spacing, w - inset, cy + spacing, paint)
            }
            else -> {
                paint.style = Paint.Style.FILL
                paint.color = glyphColor
                paint.typeface = CC_TYPEFACE
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = h * 0.62f
                // Centre on the real glyph bounds, not the font metrics.
                paint.getTextBounds("CC", 0, 2, ccBounds)
                canvas.drawText("CC", cx, cy + ccBounds.height() / 2f - ccBounds.bottom, paint)
            }
        }
    }

    companion object {
        const val GLYPH_DOT = 0
        const val GLYPH_HAMBURGER = 1
        const val GLYPH_CC = 2

        private val CC_TYPEFACE: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
}
