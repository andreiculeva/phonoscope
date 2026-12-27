package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import io.github.andreiculeva.phonoscope.probes.BatteryProbe
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The phone with its back off, drawn like a plate in an anatomy book: every organ is filled as far
 * as it is in use, coloured by how it is doing, and named on a line to the side.
 */
@SuppressLint("ViewConstructor")
class AnatomyView(c: Context, private val open: (Section) -> Unit) : ViewGroup(c) {
    private class Callout(val section: Section, val box: LinearLayout, val name: TextView, val value: TextView)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val figures = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Kit.figures; textAlign = Paint.Align.CENTER; fontFeatureSettings = "tnum" }
    private val path = Path()
    private var v = Vitals()

    private val callouts = listOf(Section.NETWORK, Section.PROCESSOR, Section.MEMORY, Section.STORAGE, Section.HEAT, Section.BATTERY).map { s ->
        val name = c.label("", 14f, Kit.regular, Kit.c.dim)
        val value = c.label("", 24f, Kit.figures).apply { maxLines = 1 }
        val box = c.column(name, value) {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, dp(4), 0)
            background = rippled(null, dpf(6f))
            isFocusable = true
            setOnClickListener { open(s) }
        }
        addView(box)
        Callout(s, box, name, value)
    }

    // Laid out in onLayout, in pixels
    private val body = RectF(); private val lenses = RectF(); private val board = RectF()
    private val chip = RectF(); private val memory = RectF(); private val storage = RectF(); private val cell = RectF(); private val port = RectF(); private val bars = RectF()

    init { setWillNotDraw(false) }

    fun update(v: Vitals) {
        this.v = v
        val unknown = "?"
        for (k in callouts) when (k.section) {
            Section.NETWORK -> { k.name.show(v.networkName); k.value.show(if (v.signalDbm < 0) "${Units.f(v.signalDbm.toFloat())} dBm" else if (v.online) context.getString(R.string.on) else context.getString(R.string.off)) }
            Section.PROCESSOR -> { k.name.show(context.getString(R.string.sec_processor)); k.value.show(if (v.cpuGhz.isNaN()) context.resources.getString(R.string.p_brief, v.coreMax.size) else Units.ghz(v.cpuGhz)) }
            Section.MEMORY -> { k.name.show(context.getString(R.string.sec_memory)); k.value.show(if (v.memTotal > 0) context.getString(R.string.of, Units.mem(v.memUsed), Units.mem(v.memTotal)) else unknown) }
            Section.STORAGE -> { k.name.show(context.getString(R.string.sec_storage)); k.value.show(if (v.diskTotal > 0) context.getString(R.string.d_brief, Units.disk(v.diskTotal - v.diskUsed)) else unknown) }
            Section.HEAT -> { k.name.show(context.getString(R.string.b_temp)); k.value.show(if (v.batteryTemp.isNaN()) unknown else Units.temp(v.batteryTemp)) }
            else -> {
                val est = v.power == PowerSource.ESTIMATED
                val into = if (v.watts.isNaN()) v.charging else v.watts > 0
                k.name.show(context.getString(if (into) (if (est) R.string.b_short_in_est else R.string.b_speed_in) else if (est) R.string.b_short_out_est else R.string.b_speed_out))
                k.value.show(if (v.watts.isNaN()) context.getString(R.string.b_speed_wait) else (if (est) "≈ " else "") + Units.watts(v.watts))
            }
        }
        invalidate()
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        val bw = min(dpf(158f), w * 0.40f)
        // Larger text needs taller lines, and the phone grows with them
        val h = max(bw * 2.06f, dpf(54f) * max(1f, resources.configuration.fontScale * .95f) * callouts.size) + dpf(8f)
        val left = dpf(20f) + bw + dpf(26f)
        for (k in callouts) k.box.measure(MeasureSpec.makeMeasureSpec((w - left - dpf(12f)).toInt(), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(((h - dpf(8f)) / callouts.size).toInt(), MeasureSpec.EXACTLY))
        setMeasuredDimension(w, h.toInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = (r - l).toFloat(); val h = (b - t).toFloat()
        val bw = min(dpf(158f), w * 0.40f); val bh = h - dpf(8f)
        body.set(dpf(20f), dpf(4f), dpf(20f) + bw, dpf(4f) + bh)
        fun at(o: RectF, x0: Float, y0: Float, x1: Float, y1: Float) = o.set(body.left + bw * x0, body.top + bh * y0, body.left + bw * x1, body.top + bh * y1)
        at(lenses, .09f, .035f, .42f, .245f)
        at(bars, .66f, .035f, .90f, .085f)
        at(board, .09f, .115f, .91f, .485f)
        at(chip, .50f, .145f, .85f, .315f)
        at(memory, .50f, .340f, .85f, .395f)
        at(storage, .15f, .420f, .85f, .465f)
        at(cell, .09f, .515f, .91f, .90f)
        at(port, .36f, .945f, .64f, .985f)
        val step = bh / callouts.size
        callouts.forEachIndexed { i, k ->
            val x = (body.right + dpf(26f)).toInt(); val y = (body.top + step * i).toInt()
            k.box.layout(x, y, x + k.box.measuredWidth, y + k.box.measuredHeight)
        }
    }

    override fun onDraw(cv: Canvas) {
        val c = Kit.c
        val line = dpf(1.75f)
        fun outline(color: Int = c.ink, width: Float = line) { p.style = Paint.Style.STROKE; p.strokeWidth = width; p.color = color; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND }
        fun fill(color: Int) { p.style = Paint.Style.FILL; p.color = color }
        val r = dpf(4f)

        // The board lies under the camera, so it goes first. It carries the heat of the whole phone.
        val heat = when { v.thermalStatus >= 3 -> c.bad; v.thermalStatus > 0 -> c.warn; else -> c.tissue }
        path.rewind()
        with(board) {
            path.moveTo(lenses.right + dpf(5f), top); path.lineTo(right, top); path.lineTo(right, bottom); path.lineTo(left, bottom)
            path.lineTo(left, lenses.bottom + dpf(5f)); path.lineTo(lenses.right + dpf(5f), lenses.bottom + dpf(5f)); path.close()
        }
        fill(heat); cv.drawPath(path, p)

        // Camera
        fill(c.ground); cv.drawRoundRect(lenses, dpf(9f), dpf(9f), p)
        outline(); cv.drawRoundRect(lenses, dpf(9f), dpf(9f), p)
        val lr = min(lenses.width() * .24f, lenses.height() * .165f)
        for ((fx, fy) in listOf(.34f to .24f, .34f to .74f, .74f to .49f)) {
            val x = lenses.left + lenses.width() * fx; val y = lenses.top + lenses.height() * fy
            outline(); cv.drawCircle(x, y, lr, p); fill(c.ink); cv.drawCircle(x, y, lr * .38f, p)
        }

        // Signal
        for (i in 0 until 4) {
            val bw = bars.width() / 5.5f; val x = bars.left + i * bw * 1.5f
            fill(if (i < v.signalLevel) c.trace else c.line)
            cv.drawRect(x, bars.bottom - bars.height() * (.34f + .22f * i), x + bw, bars.bottom, p)
        }

        // Processor: one compartment per core, as full as its clock is high
        val n = max(1, v.coreMax.size)
        fill(c.ground); cv.drawRoundRect(chip, r, r, p)
        val rows = if (n > 3) 2 else 1; val cols = ceil(n / rows.toFloat()).toInt()
        val pad = dpf(4f); val gap = dpf(2f)
        val cw = (chip.width() - 2 * pad - gap * (cols - 1)) / cols; val ch = (chip.height() - 2 * pad - gap * (rows - 1)) / rows
        for (i in 0 until n) {
            val x = chip.left + pad + (i % cols) * (cw + gap); val y = chip.top + pad + (i / cols) * (ch + gap)
            fill(c.tissue); cv.drawRect(x, y, x + cw, y + ch, p)
            val top = v.coreMax.getOrElse(i) { 0f }; val f = v.coreFreq.getOrElse(i) { 0f }
            if (top > 0 && f > 0) { fill(c.trace); cv.drawRect(x, y + ch * (1 - (f / top).coerceIn(.04f, 1f)), x + cw, y + ch, p) }
        }
        outline(); cv.drawRoundRect(chip, r, r, p)

        // Memory and storage fill from the left
        fun gauge(o: RectF, share: Float, color: Int) {
            fill(c.ground); cv.drawRoundRect(o, r, r, p)
            if (share > 0) { cv.save(); path.rewind(); path.addRoundRect(o, r, r, Path.Direction.CW); cv.clipPath(path); fill(color); cv.drawRect(o.left, o.top, o.left + o.width() * share.coerceIn(0f, 1f), o.bottom, p); cv.restore() }
            outline(); cv.drawRoundRect(o, r, r, p)
        }
        gauge(memory, if (v.memTotal > 0) v.memUsed.toFloat() / v.memTotal else 0f, if (v.memLow) c.bad else c.trace)
        val disk = if (v.diskTotal > 0) v.diskUsed.toFloat() / v.diskTotal else 0f
        gauge(storage, disk, if (disk > .95f) c.bad else if (disk > .9f) c.warn else c.trace)

        // Battery: the level is the level of the liquid, its colour the temperature
        val state = BatteryProbe.tempLevel(v.batteryTemp)
        val ink = if (state == Level.WARN || state == Level.BAD) c.of(state) else if (v.level <= 15 && !v.plugged) c.bad else c.trace
        val br = dpf(8f)
        fill(c.tissue); cv.drawRoundRect(cell, br, br, p)
        val share = if (v.level.isNaN()) 0f else v.level / 100
        cv.save(); path.rewind(); path.addRoundRect(cell, br, br, Path.Direction.CW); cv.clipPath(path)
        fill(ink); cv.drawRect(cell.left, cell.bottom - cell.height() * share, cell.right, cell.bottom, p); cv.restore()
        outline(); cv.drawRoundRect(cell, br, br, p)
        if (!v.level.isNaN()) {
            figures.textSize = cell.width() * .36f
            val text = Units.percent(v.level); val y = cell.centerY() + figures.textSize * .33f; val surface = cell.bottom - cell.height() * share
            // The figure changes colour where the liquid crosses it
            cv.save(); cv.clipRect(cell.left, cell.top, cell.right, surface); figures.color = c.ink; cv.drawText(text, cell.centerX(), y, figures); cv.restore()
            cv.save(); cv.clipRect(cell.left, surface, cell.right, cell.bottom); figures.color = c.onAccent; cv.drawText(text, cell.centerX(), y, figures); cv.restore()
        }

        // Port, and which way the power goes through it
        fill(if (v.plugged) c.trace else c.ground); cv.drawRoundRect(port, port.height() / 2, port.height() / 2, p)
        outline(); cv.drawRoundRect(port, port.height() / 2, port.height() / 2, p)

        // The case goes last and closes everything in
        outline(width = dpf(2.5f)); val cr = body.width() * .15f; cv.drawRoundRect(body, cr, cr, p)

        // Leader lines
        val organs = listOf(bars.right to bars.centerY(), chip.right - dpf(5f) to chip.centerY(), memory.right - dpf(5f) to memory.centerY(),
            storage.right - dpf(5f) to storage.centerY(), cell.right - dpf(8f) to cell.top + cell.height() * .28f, cell.right - dpf(8f) to cell.top + cell.height() * .82f)
        callouts.forEachIndexed { i, k ->
            val (ox, oy) = organs[i]
            val y = k.box.top + k.box.height / 2f; val x = k.box.left.toFloat()
            outline(c.ink, dpf(1f))
            path.rewind(); path.moveTo(ox, oy); path.lineTo(body.right + dpf(9f), if (kotlin.math.abs(y - oy) < dpf(6f)) y else oy + (y - oy) * .35f); path.lineTo(x, y); cv.drawPath(path, p)
            fill(c.ground); cv.drawCircle(ox, oy, dpf(4f), p); fill(c.ink); cv.drawCircle(ox, oy, dpf(2.5f), p)
        }
    }

    private fun organ(x: Float, y: Float): Section? = when {
        lenses.contains(x, y) -> Section.CAMERA
        chip.contains(x, y) -> Section.PROCESSOR
        memory.contains(x, y) -> Section.MEMORY
        storage.contains(x, y) -> Section.STORAGE
        cell.contains(x, y) || port.contains(x, y) -> Section.BATTERY
        body.contains(x, y) && y < board.top -> Section.NETWORK
        body.contains(x, y) && y < board.bottom -> Section.HEAT
        else -> null
    }

    @SuppressLint("ClickableViewAccessibility") // The callouts do the same for screen readers
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val s = organ(e.x, e.y) ?: return false
        if (e.actionMasked == MotionEvent.ACTION_UP) open(s)
        return true
    }
}
