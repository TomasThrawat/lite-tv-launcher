package dev.lite.launcher

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Home-screen clock text. Calendar, buffers and spans are reused across ticks
 * to avoid GC pressure over long uptimes.
 */
internal class ClockFormatter {

    private val cal = Calendar.getInstance()
    private val chars = CharArray(8)
    private val ssb = SpannableStringBuilder()
    private val amPmSize = RelativeSizeSpan(0.42f)
    private val amPmFace = TypefaceSpan("sans-serif-thin")
    private val amPmStyle = StyleSpan(Typeface.NORMAL)
    private val dateSize = RelativeSizeSpan(0.40f)
    private val dateFace = TypefaceSpan("sans-serif")
    private val dateColor = ForegroundColorSpan(0xB3FFFFFF.toInt())

    private var lastShownMinute = -1
    private var lastShownDayOfYear = -1
    private var lastShownWithDate = false
    private var lastShownAs24h = false

    fun shouldRepaint(ms: Long, showDate: Boolean, use24h: Boolean): Boolean {
        cal.timeInMillis = ms
        return showDate != lastShownWithDate ||
            use24h != lastShownAs24h ||
            cal.get(Calendar.MINUTE) != lastShownMinute ||
            cal.get(Calendar.DAY_OF_YEAR) != lastShownDayOfYear
    }

    /** Forces the next [shouldRepaint] to return true. */
    fun reset() {
        lastShownMinute = -1
        lastShownDayOfYear = -1
    }

    /** Calendar captures its zone once, so zone changes must be pushed in. */
    fun setTimeZone(tz: TimeZone?) {
        if (tz != null) cal.timeZone = tz
    }

    /** Returns the pooled builder; callers must not mutate it. */
    fun format(ms: Long, showDate: Boolean, use24h: Boolean): CharSequence {
        cal.timeInMillis = ms
        val minute = cal.get(Calendar.MINUTE)
        lastShownMinute = minute
        lastShownDayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        lastShownWithDate = showDate
        lastShownAs24h = use24h

        var pos = 0
        var amStart = 0
        fun put(c: Char) {
            chars[pos++] = c
        }
        val hour = if (use24h) {
            cal.get(Calendar.HOUR_OF_DAY)
        } else {
            cal.get(Calendar.HOUR).let { if (it == 0) 12 else it }
        }
        if (use24h || hour >= 10) put('0' + hour / 10)
        put('0' + hour % 10)
        put(':')
        put('0' + minute / 10)
        put('0' + minute % 10)
        if (!use24h) {
            put(' ')
            amStart = pos
            put(if (cal.get(Calendar.AM_PM) == Calendar.AM) 'A' else 'P')
            put('M')
        }

        ssb.clear()
        ssb.clearSpans()
        ssb.append(String(chars, 0, pos))
        if (!use24h) {
            span(amPmSize, amStart, pos)
            span(amPmFace, amStart, pos)
            span(amPmStyle, amStart, pos)
        }

        if (showDate) {
            ssb.append('\n')
            val lineStart = ssb.length
            val day = cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.SHORT, Locale.getDefault())
            val month = cal.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.getDefault())
            if (!day.isNullOrEmpty()) ssb.append(day).append(", ")
            ssb.append(cal.get(Calendar.DAY_OF_MONTH).toString())
            if (!month.isNullOrEmpty()) ssb.append(' ').append(month)
            span(dateSize, lineStart, ssb.length)
            span(dateFace, lineStart, ssb.length)
            span(dateColor, lineStart, ssb.length)
        }
        return ssb
    }

    private fun span(what: Any, start: Int, end: Int) {
        ssb.setSpan(what, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    companion object {
        /** Delay to just after the next minute boundary. */
        @JvmStatic
        fun nextMinuteDelay(now: Long): Long = 60_000L - (now % 60_000L) + 50L
    }
}
