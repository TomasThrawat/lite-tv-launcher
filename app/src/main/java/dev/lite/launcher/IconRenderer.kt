package dev.lite.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Turns launcher icon drawables into the bitmaps the shelf and drawer render.
 * Thread safe: scratch objects are per thread and the shared paints are only
 * read after init (except the tile paint, whose colour is constant).
 */
internal object IconRenderer {

    private val matrixTL = object : ThreadLocal<Matrix>() {
        override fun initialValue() = Matrix()
    }

    /** Packed (x,y) sample points for [needsFill]. */
    private val fillPtsTL = object : ThreadLocal<IntArray>() {
        override fun initialValue() = IntArray(24)
    }

    private val rectTL = object : ThreadLocal<RectF>() {
        override fun initialValue() = RectF()
    }

    /** Corner radius as a fraction of the icon side. */
    const val CORNER_FRAC = 0.22f

    @JvmStatic
    fun cornerRadiusPx(sz: Int): Int = (sz * CORNER_FRAC).roundToInt()

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val srcInPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    }
    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    /** SRC_ATOP keeps the plate's anti-aliased edge alpha. */
    private val srcAtopPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun newBitmap(w: Int, h: Int): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    private fun scratchRect(w: Int, h: Int): RectF =
        rectTL.get()!!.apply { set(0f, 0f, w.toFloat(), h.toFloat()) }

    /** App banner scaled to cover a rounded w x h tile (center crop). */
    @JvmStatic
    fun processBannerArt(d: Drawable?, w: Int, h: Int, corner: Int): Bitmap? {
        if (d == null || w <= 0 || h <= 0) return null
        var iw = d.intrinsicWidth
        var ih = d.intrinsicHeight
        if (iw <= 0 || ih <= 0) {
            iw = w
            ih = h
        }
        val scale = max(w.toFloat() / iw, h.toFloat() / ih)
        val dw = max(1, (iw * scale).roundToInt())
        val dh = max(1, (ih * scale).roundToInt())
        val art = newBitmap(dw, dh)
        d.setBounds(0, 0, dw, dh)
        d.draw(Canvas(art))

        val out = newBitmap(w, h)
        val c = Canvas(out)
        val sc = c.saveLayer(0f, 0f, w.toFloat(), h.toFloat(), null)
        c.drawRoundRect(scratchRect(w, h), corner.toFloat(), corner.toFloat(), maskPaint)
        c.drawBitmap(art, (w - dw) / 2f, (h - dh) / 2f, srcInPaint)
        c.restoreToCount(sc)
        art.recycle()
        return out
    }

    /** Dark tile with the app icon centred, for apps without a banner. */
    @JvmStatic
    fun generateBannerTile(icon: Drawable?, w: Int, h: Int, corner: Int): Bitmap? {
        if (w <= 0 || h <= 0) return null
        val out = newBitmap(w, h)
        val c = Canvas(out)
        tilePaint.color = 0xFF2A2A30.toInt()
        c.drawRoundRect(scratchRect(w, h), corner.toFloat(), corner.toFloat(), tilePaint)
        if (icon != null) {
            val isz = (h * 0.62f).roundToInt()
            val ix = (w - isz) / 2
            val iy = (h - isz) / 2
            icon.setBounds(ix, iy, ix + isz, iy + isz)
            icon.draw(c)
        }
        return out
    }

    private fun slatePaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF1E2A38.toInt()
    }

    private fun glyphPaint(stroke: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = 0xFFE6F0FF.toInt()
    }

    /** Tile for a hardware TV input: monitor glyph plus the input label. */
    @JvmStatic
    fun generateInputTile(w: Int, h: Int, corner: Int, label: String?, density: Float): Bitmap? {
        if (w <= 0 || h <= 0) return null
        val out = newBitmap(w, h)
        val c = Canvas(out)
        c.drawRoundRect(
            RectF(0f, 0f, w.toFloat(), h.toFloat()),
            corner.toFloat(), corner.toFloat(), slatePaint()
        )

        val glyph = glyphPaint(max(density, h * 0.035f))
        val cx = w / 2f
        val screenW = w * 0.30f
        val screenH = h * 0.26f
        val top = h * 0.20f
        val screen = RectF(cx - screenW / 2f, top, cx + screenW / 2f, top + screenH)
        val sc = min(screenW, screenH) * 0.18f
        c.drawRoundRect(screen, sc, sc, glyph)
        val standY = top + screenH + h * 0.06f
        c.drawLine(cx, top + screenH, cx, standY, glyph)
        c.drawLine(cx - screenW * 0.24f, standY, cx + screenW * 0.24f, standY, glyph)

        if (!label.isNullOrEmpty()) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                textSize = h * 0.17f
            }
            val maxW = w * 0.86f
            while (tp.measureText(label) > maxW && tp.textSize > 8f) {
                tp.textSize -= 1f
            }
            c.drawText(label, cx, h * 0.86f, tp)
        }
        return out
    }

    /** Square, label-free input glyph for the chip strips. */
    @JvmStatic
    fun generateInputGlyphIcon(sz: Int, density: Float): Bitmap? {
        if (sz <= 0) return null
        val out = newBitmap(sz, sz)
        val c = Canvas(out)
        c.drawRect(0f, 0f, sz.toFloat(), sz.toFloat(), slatePaint())

        val glyph = glyphPaint(max(density, sz * 0.06f))
        val cx = sz / 2f
        val cy = sz / 2f
        val scrW = sz * 0.46f
        val scrH = sz * 0.34f
        val top = cy - scrH * 0.62f
        val screen = RectF(cx - scrW / 2f, top, cx + scrW / 2f, top + scrH)
        val r = min(scrW, scrH) * 0.18f
        c.drawRoundRect(screen, r, r, glyph)
        val standY = top + scrH + sz * 0.12f
        c.drawLine(cx, top + scrH, cx, standY, glyph)
        c.drawLine(cx - scrW * 0.26f, standY, cx + scrW * 0.26f, standY, glyph)
        return out
    }

    /** Rounded-square sz x sz icon; adds a white plate behind transparent icons. */
    @JvmStatic
    fun process(d: Drawable?, sz: Int): Bitmap? {
        if (d == null) return null
        if (d is AdaptiveIconDrawable) {
            val bleed = (sz * 18f / 108f).roundToInt()
            val full = sz + bleed * 2
            val layers = newBitmap(sz, sz)
            val c = Canvas(layers)
            d.background?.let {
                it.setBounds(-bleed, -bleed, full - bleed, full - bleed)
                it.draw(c)
            }
            d.foreground?.let {
                it.setBounds(-bleed, -bleed, full - bleed, full - bleed)
                it.draw(c)
            }
            if (!needsFill(layers, sz)) return clipToRoundedSquare(layers, sz)
            val inset = (sz * 0.14f).roundToInt()
            val scale = (sz - inset * 2).toFloat() / sz
            return plate(layers, sz, scale, inset)
        }
        val raw = renderDrawable(d, sz)
        if (!needsFill(raw, sz)) return clipToRoundedSquare(raw, sz)
        val csz = (sz * 0.72f).roundToInt()
        return plate(raw, sz, csz.toFloat() / sz, (sz - csz) / 2)
    }

    /** White rounded plate with [src] scaled and inset on top. Recycles [src]. */
    private fun plate(src: Bitmap, sz: Int, scale: Float, inset: Int): Bitmap {
        val out = newBitmap(sz, sz)
        val canvas = Canvas(out)
        val rad = cornerRadiusPx(sz).toFloat()
        canvas.drawRoundRect(scratchRect(sz, sz), rad, rad, whiteFill)
        val mx = matrixTL.get()!!
        mx.setScale(scale, scale)
        mx.postTranslate(inset.toFloat(), inset.toFloat())
        canvas.drawBitmap(src, mx, srcAtopPaint)
        src.recycle()
        return out
    }

    /** True when at least 6 of 12 edge/corner samples are transparent. */
    private fun needsFill(src: Bitmap, sz: Int): Boolean {
        val inset = max(1, sz / 16)
        val e = sz - 1 - inset
        val q = sz / 8
        val qe = sz - q - 1
        val m = sz / 2
        val pts = fillPtsTL.get()!!
        fun put(i: Int, x: Int, y: Int) {
            pts[i * 2] = x
            pts[i * 2 + 1] = y
        }
        put(0, inset, inset); put(1, e, inset); put(2, inset, e); put(3, e, e)
        put(4, m, inset); put(5, inset, m); put(6, e, m); put(7, m, e)
        put(8, q, q); put(9, qe, q); put(10, q, qe); put(11, qe, qe)
        var trans = 0
        for (i in 0 until 24 step 2) {
            if (Color.alpha(src.getPixel(pts[i], pts[i + 1])) < 30) trans++
        }
        return trans >= 6
    }

    private fun renderDrawable(d: Drawable, sz: Int): Bitmap {
        if (d is BitmapDrawable) {
            val src: Bitmap? = d.bitmap
            if (src != null && !src.isRecycled && src.width > 0 && src.height > 0) {
                val out = newBitmap(sz, sz)
                val mx = matrixTL.get()!!
                mx.setScale(sz.toFloat() / src.width, sz.toFloat() / src.height)
                Canvas(out).drawBitmap(src, mx, drawPaint)
                return out
            }
        }
        val out = newBitmap(sz, sz)
        d.setBounds(0, 0, sz, sz)
        d.draw(Canvas(out))
        return out
    }

    /** Recycles [src]. */
    private fun clipToRoundedSquare(src: Bitmap, sz: Int): Bitmap {
        val out = newBitmap(sz, sz)
        val c = Canvas(out)
        val sc = c.saveLayer(0f, 0f, sz.toFloat(), sz.toFloat(), null)
        val rad = cornerRadiusPx(sz).toFloat()
        c.drawRoundRect(scratchRect(sz, sz), rad, rad, maskPaint)
        c.drawBitmap(src, 0f, 0f, srcInPaint)
        c.restoreToCount(sc)
        src.recycle()
        return out
    }
}
