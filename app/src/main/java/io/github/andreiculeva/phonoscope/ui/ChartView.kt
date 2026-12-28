package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.History
import io.github.andreiculeva.phonoscope.core.Units
import io.github.andreiculeva.phonoscope.core.text
import kotlin.math.*

/** The last two minutes of one value, or of two that share a scale. An estimate is drawn dashed. */
@SuppressLint("ViewConstructor")
class ChartView(c: Context) : View(c) {
    var ids: List<String> = emptyList()
        set(v) { if (field != v) { field = v; bottom = Float.NaN; finger = Float.NaN } }
    var names: List<String> = emptyList()
    var fmt: (Float) -> String = { Units.f(it, 1) }
    var estimate = false

    private val values = Array(2) { FloatArray(640) }
    private val stamps = Array(2) { LongArray(640) }
    private val counts = IntArray(2)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.regular; textSize = c.sp(12.5f).toFloat(); fontFeatureSettings = "tnum" }
    private val path = Path()
    private val dash = DashPathEffect(floatArrayOf(dpf(6f), dpf(5f)), 0f)
    private var bottom = Float.NaN
    private var top = 0f
    private var step = 1f
    private var finger = Float.NaN
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(c).scaledTouchSlop

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** Height of the plot, unless the place it is in decides. */
    var plotDp = 118

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else dp(plotDp) + context.sp(20f))

    /** Values that count from nothing keep zero in view, and none spans so little that noise looks like news. */
    private fun rules(id: String): Pair<Boolean, Float> = when (id) {
        "battery.power" -> true to 1f
        "battery.current" -> true to 200f
        "net.down" -> true to 100_000f
        "battery.temp", "heat.battery", "heat.hottest" -> false to 3f
        "battery.level", "heat.headroom", "cpu.room", "gpu.room" -> false to 10f
        "battery.voltage" -> false to 0.1f
        "memory.used", "memory.available" -> false to 2.5e8f
        "disk.used", "disk.free" -> false to 1e9f
        "mobile.dbm", "wifi.rssi", "signal" -> false to 15f
        else -> (id.startsWith("cpu.")) to (if (id.startsWith("cpu.")) 1000f else 0f)
    }

    private fun scale(lo0: Float, hi0: Float) {
        val (zero, least) = rules(ids[0])
        var lo = if (zero) min(lo0, 0f) else lo0
        var hi = if (zero) max(hi0, 0f) else hi0
        val span = max(hi - lo, max(least, max(abs(hi) * 0.02f, 1e-6f)))
        if (zero && lo == 0f) hi = max(hi, span) else if (zero && hi == 0f) lo = -span
        else { val mid = (hi + lo) / 2; lo = min(lo, mid - span / 2); hi = max(hi, mid + span / 2) }
        val raw = (hi - lo) / 2
        val ten = 10f.pow(floor(log10(raw)))
        val s = (listOf(1f, 2f, 5f, 10f).first { it * ten >= raw * 0.999f }) * ten
        val b = floor(lo / s + 0.001f) * s; val t = ceil(hi / s - 0.001f) * s
        // The scale only moves when it has to. One that follows every twitch is unreadable.
        val fits = !bottom.isNaN() && lo >= bottom && hi <= top
        if (fits && (top - bottom) <= (t - b) * 2.6f) return
        bottom = b; top = t; step = s
    }

    override fun onDraw(cv: Canvas) {
        if (ids.isEmpty()) return
        val now = SystemClock.elapsedRealtime(); val from = now - WINDOW
        var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
        for ((k, id) in ids.withIndex()) {
            counts[k] = History.ring(id).copy(from, stamps[k], values[k])
            for (i in 0 until counts[k]) { lo = min(lo, values[k][i]); hi = max(hi, values[k][i]) }
        }
        val c = Kit.c
        val gutter = context.sp(62f).toFloat()
        val w = width - gutter; val h0 = dpf(8f); val h = height - context.sp(20f).toFloat() - dpf(4f)
        fun x(t: Long) = (w - dpf(5f)) * (t - from) / WINDOW
        text.color = c.dim; text.textAlign = Paint.Align.LEFT
        cv.drawText(context.text(R.string.minutes_ago), 0f, height - dpf(3f), text)
        text.textAlign = Paint.Align.RIGHT
        cv.drawText(context.text(R.string.now), w, height - dpf(3f), text)
        p.style = Paint.Style.STROKE; p.strokeWidth = max(1f, dpf(1f)); p.color = c.line; p.pathEffect = null
        if (lo > hi) { cv.drawLine(0f, h, w, h, p); return }
        scale(lo, hi)
        fun y(v: Float) = h - (v - bottom) / (top - bottom) * (h - h0)

        var n = (bottom / step).roundToInt()
        while (n * step <= top + step / 2) {
            val b = y(n * step)
            p.color = if (n == 0 && bottom < 0) c.dim else c.line
            cv.drawLine(0f, b, w, b, p)
            text.textAlign = Paint.Align.RIGHT; text.color = c.dim
            cv.drawText(fmt(n * step), width.toFloat(), b + text.textSize * 0.35f, text)
            n++
        }
        for (k in ids.indices.reversed()) {
            val m = counts[k]; if (m == 0) continue
            path.rewind()
            for (i in 0 until m) { val a = max(0f, x(stamps[k][i])); val b = y(values[k][i]); if (i == 0) path.moveTo(a, b) else path.lineTo(a, b) }
            val color = if (estimate) c.estimate else if (k == 0) c.trace else c.trace2
            p.style = Paint.Style.STROKE; p.color = color; p.strokeWidth = dpf(2.25f); p.strokeJoin = Paint.Join.ROUND; p.strokeCap = Paint.Cap.ROUND
            p.pathEffect = if (estimate) dash else null
            cv.drawPath(path, p)
            p.pathEffect = null; p.style = Paint.Style.FILL
            cv.drawCircle(x(stamps[k][m - 1]), y(values[k][m - 1]), dpf(4f), p)
        }
        if (!finger.isNaN()) cross(cv, now, from, w, h, ::x, ::y)
    }

    private fun cross(cv: Canvas, now: Long, from: Long, w: Float, h: Float, x: (Long) -> Float, y: (Float) -> Float) {
        val at = from + (finger / (w - dpf(5f)) * WINDOW).toLong()
        val lines = ArrayList<String>(); var stamp = 0L
        val hits = ids.indices.mapNotNull { k -> (0 until counts[k]).minByOrNull { abs(stamps[k][it] - at) }?.let { k to it } }
        for ((k, i) in hits) { stamp = stamps[k][i]; lines += (names.getOrNull(k)?.let { "$it " } ?: "") + (if (estimate) "≈ " else "") + fmt(values[k][i]) }
        if (hits.isEmpty()) return
        lines += context.text(R.string.ago, Units.span(now - stamp))
        val cx = x(stamp).coerceIn(0f, w)
        p.style = Paint.Style.FILL; p.color = Kit.c.ink
        cv.drawRect(cx - dpf(0.5f), 0f, cx + dpf(0.5f), h, p)
        for ((k, i) in hits) cv.drawCircle(cx, y(values[k][i]), dpf(4.5f), p)
        text.textAlign = Paint.Align.LEFT
        val line = text.textSize * 1.35f; val bw = lines.maxOf { text.measureText(it) } + dpf(20f); val bh = line * lines.size + dpf(12f)
        val bx = if (cx + dpf(10f) + bw < width) cx + dpf(10f) else cx - dpf(10f) - bw
        cv.drawRoundRect(bx, 0f, bx + bw, bh, dpf(8f), dpf(8f), p)
        text.color = Kit.c.card
        lines.forEachIndexed { i, s -> cv.drawText(s, bx + dpf(10f), dpf(3f) + line * (i + 1), text) }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled) return false // A graph that is part of a button leaves the touch to it
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; finger = e.x }
            MotionEvent.ACTION_MOVE -> { finger = e.x; if (abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) parent.requestDisallowInterceptTouchEvent(true) }
            else -> finger = Float.NaN
        }
        invalidate()
        return true
    }

    private companion object { const val WINDOW = 120_000L }
}
