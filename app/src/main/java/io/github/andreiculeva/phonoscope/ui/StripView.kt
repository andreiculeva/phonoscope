package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.History
import io.github.andreiculeva.phonoscope.core.Units
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Two minutes of a value on heart-monitor paper. The paper is the scale: a large square is ten
 * seconds wide and one labelled step high, and it moves with the trace.
 */
@SuppressLint("ViewConstructor")
class StripView(c: Context, private val touch: Boolean) : View(c) {
    /** One or two series that share a scale. */
    var ids: List<String> = emptyList()
    var fmt: (Float) -> String = { Units.f(it, 1) }
    /** Keeps zero in view, for values where the distance from nothing matters. */
    var zero = false
    /** The least the scale may span, so that noise does not look like news. */
    var least = 0f
    var names: List<String> = emptyList()

    private val values = Array(2) { FloatArray(640) }
    private val stamps = Array(2) { LongArray(640) }
    private val counts = IntArray(2)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.regular; textSize = 12f * resources.displayMetrics.scaledDensity(); fontFeatureSettings = "tnum" }
    private val path = Path()
    private var finger = Float.NaN
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(c).scaledTouchSlop

    init { setBackgroundColor(Kit.c.paper); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(cv: Canvas) {
        val now = SystemClock.elapsedRealtime()
        val from = now - WINDOW
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for ((k, id) in ids.withIndex()) {
            counts[k] = History.ring(id).copy(from, stamps[k], values[k])
            for (i in 0 until counts[k]) { lo = min(lo, values[k][i]); hi = max(hi, values[k][i]) }
        }
        val w = width.toFloat(); val h = height.toFloat()
        fun x(t: Long) = w * (t - from) / WINDOW - dpf(10f)
        val none = lo > hi
        if (none) { lo = 0f; hi = 1f }
        if (zero) { lo = min(lo, 0f); hi = max(hi, 0f) }
        val span = max(max(hi - lo, least), max(abs(hi) * 0.02f, 1e-6f))
        val mid = (hi + lo) / 2
        if (zero && lo == 0f) hi = max(hi, span) else if (zero && hi == 0f) lo = min(lo, -span) else { lo = min(lo, mid - span / 2); hi = max(hi, mid + span / 2) }
        // A step that people count in, and small squares of a fifth of it
        val raw = (hi - lo) / 2.2f
        val ten = 10f.pow(floor(log10(raw)))
        val step = (listOf(1f, 2f, 5f, 10f).firstOrNull { it * ten >= raw } ?: 10f) * ten
        val small = step / 5
        val bottom = floor(lo / small - 0.6f) * small; val top = ceil(hi / small + 0.6f) * small
        fun y(v: Float) = h - (v - bottom) / (top - bottom) * h

        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, dpf(0.5f))
        // Time lines are pinned to the clock, so the paper travels with the trace
        val squares = h / ((top - bottom) / small)
        if (w * 2000f / WINDOW > dpf(3.5f)) { p.color = Kit.c.fine; var t = now / 2000 * 2000; while (x(t) > 0) { val a = x(t); cv.drawLine(a, 0f, a, h, p); t -= 2000 } }
        if (squares > dpf(3.5f)) { p.color = Kit.c.fine; var n = ceil(bottom / small).toInt(); while (n * small <= top) { val b = y(n * small); cv.drawLine(0f, b, w, b, p); n++ } }
        p.color = Kit.c.coarse; p.strokeWidth = max(1f, dpf(1f))
        var t = now / 10_000 * 10_000
        while (x(t) > 0) { val a = x(t); cv.drawLine(a, 0f, a, h, p); t -= 10_000 }
        val first = ceil(bottom / step).toInt(); val last = floor(top / step).toInt()
        for (n in first..last) { val b = y(n * step); cv.drawLine(0f, b, w, b, p) }
        if (zero && bottom < 0 && top > 0) { p.color = Kit.c.dim; cv.drawLine(0f, y(0f), w, y(0f), p) }
        if (none) return

        // Direct names for two lines, a dot of the line's colour beside words in ink
        for (k in ids.indices.reversed()) {
            val n = counts[k]; if (n == 0) continue
            path.rewind()
            for (i in 0 until n) { val a = x(stamps[k][i]); val b = y(values[k][i]); if (i == 0) path.moveTo(a, b) else path.lineTo(a, b) }
            p.style = Paint.Style.STROKE; p.color = if (k == 0) Kit.c.trace else Kit.c.trace2
            p.strokeWidth = dpf(2f); p.strokeJoin = Paint.Join.ROUND; p.strokeCap = Paint.Cap.ROUND
            cv.drawPath(path, p)
            val ex = x(stamps[k][n - 1]); val ey = y(values[k][n - 1])
            p.style = Paint.Style.FILL
            val dot = p.color
            p.color = Kit.c.paper; cv.drawCircle(ex, ey, dpf(6f), p)
            p.color = dot; cv.drawCircle(ex, ey, dpf(4f), p)
        }

        // The scale, on patches of clean paper
        for (n in first..last) {
            val b = y(n * step)
            if (b < text.textSize * 0.9f || b > h - text.textSize * 0.4f) continue
            tag(cv, fmt(n * step), dpf(20f), b + text.textSize * 0.35f, Kit.c.dim)
        }
        if (!finger.isNaN()) cross(cv, now, from, ::x, ::y)
    }

    private fun tag(cv: Canvas, s: String, x: Float, y: Float, color: Int) {
        val tw = text.measureText(s)
        p.style = Paint.Style.FILL; p.color = Kit.c.paper
        cv.drawRect(x - dpf(3f), y - text.textSize * 0.9f, x + tw + dpf(3f), y + text.textSize * 0.25f, p)
        text.color = color; cv.drawText(s, x, y, text)
    }

    private fun cross(cv: Canvas, now: Long, from: Long, x: (Long) -> Float, y: (Float) -> Float) {
        val at = from + ((finger + dpf(10f)) / width * WINDOW).toLong()
        val lines = ArrayList<String>()
        var stamp = 0L
        for (k in ids.indices) {
            val i = (0 until counts[k]).minByOrNull { abs(stamps[k][it] - at) } ?: continue
            stamp = stamps[k][i]
            lines += (names.getOrNull(k)?.let { "$it " } ?: "") + fmt(values[k][i])
        }
        if (lines.isEmpty()) return
        lines += context.getString(R.string.ago, Units.span(now - stamp))
        val cx = x(stamp).coerceIn(0f, width.toFloat())
        p.style = Paint.Style.STROKE; p.strokeWidth = dpf(1f); p.color = Kit.c.ink
        cv.drawLine(cx, 0f, cx, height.toFloat(), p)
        for (k in ids.indices) {
            val i = (0 until counts[k]).minByOrNull { abs(stamps[k][it] - at) } ?: continue
            p.style = Paint.Style.FILL; p.color = Kit.c.paper; cv.drawCircle(cx, y(values[k][i]), dpf(6f), p)
            p.color = if (k == 0) Kit.c.trace else Kit.c.trace2; cv.drawCircle(cx, y(values[k][i]), dpf(4f), p)
        }
        val line = text.textSize * 1.3f; val bw = lines.maxOf { text.measureText(it) } + dpf(16f); val bh = line * lines.size + dpf(8f)
        val bx = if (cx + dpf(10f) + bw < width) cx + dpf(10f) else cx - dpf(10f) - bw
        p.style = Paint.Style.FILL; p.color = Kit.c.ink
        cv.drawRoundRect(bx, dpf(6f), bx + bw, dpf(6f) + bh, dpf(4f), dpf(4f), p)
        text.color = Kit.c.ground
        lines.forEachIndexed { i, s -> cv.drawText(s, bx + dpf(8f), dpf(6f) + line * (i + 1), text) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!touch) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; finger = e.x }
            MotionEvent.ACTION_MOVE -> { finger = e.x; if (abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) parent.requestDisallowInterceptTouchEvent(true) }
            else -> finger = Float.NaN
        }
        invalidate()
        return true
    }

    companion object {
        const val WINDOW = 120_000L
        @Suppress("DEPRECATION") private fun android.util.DisplayMetrics.scaledDensity() = scaledDensity
    }
}
