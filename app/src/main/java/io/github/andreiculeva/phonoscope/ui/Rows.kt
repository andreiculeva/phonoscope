package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

/** Shown where a value used to be, so that its place is not taken by the next one. */
const val GONE_VALUE = "–"

/** How full something is. */
@SuppressLint("ViewConstructor")
class BarView(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var share = 0f; set(v) { val n = if (v.isNaN()) 0f else v.coerceIn(0f, 1f); if (n != field) { field = n; invalidate() } }
    var color = Kit.c.trace; set(v) { if (v != field) { field = v; invalidate() } }
    override fun onDraw(cv: Canvas) {
        val h = height.toFloat(); val r = h / 2
        p.color = Kit.c.track; cv.drawRoundRect(0f, 0f, width.toFloat(), h, r, r, p)
        if (share > 0) { p.color = color; cv.drawRoundRect(0f, 0f, maxOf(h, width * share), h, r, r, p) }
    }
}

/** Says in a word whether the phone measured a value or the app worked it out. */
@SuppressLint("ViewConstructor")
class TagView(c: Context) : TextView(c) {
    private var kind: Kind? = null
    init { textSize = 12f; typeface = Kit.semi; includeFontPadding = false; gravity = Gravity.CENTER; setPadding(dp(8), dp(3), dp(8), dp(3)); show(Kind.PLAIN) }
    fun show(k: Kind) {
        if (k == kind) return
        kind = k
        visibility = if (k == Kind.PLAIN) View.INVISIBLE else View.VISIBLE
        val color = if (k == Kind.ESTIMATE) Kit.c.estimate else Kit.c.accent
        text = context.getString(if (k == Kind.ESTIMATE) R.string.tag_estimate else R.string.tag_measured)
        setTextColor(if (k == Kind.ESTIMATE) Kit.c.card else color)
        // The estimate is the one to notice, so it is the one that is filled in
        background = if (k == Kind.ESTIMATE) rounded(color, dpf(10f)) else rounded(0, dpf(10f), dp(1), color)
    }
}

/** A list on one surface, with a hairline between its lines. */
fun LinearLayout.line(v: View) {
    if (childCount > 0) addView(context.divider(), lp(MATCH, maxOf(1, dp(1)), l = dp(16), r = dp(16)))
    addView(v, lp(MATCH, WRAP))
}

/** What a reading means, and its last two minutes. Opens under it. */
fun Context.details(item: Item): Pair<LinearLayout, ChartView?> {
    var chart: ChartView? = null
    val box = column {
        setPadding(dp(16), 0, dp(16), dp(16))
        item.note?.let { t -> addView(label(t, 15f, Kit.regular, Kit.c.dim).apply { setLineSpacing(0f, 1.3f) }, lp(MATCH, WRAP, b = if (item.num.isNaN()) 0 else dp(12))) }
        if (!item.num.isNaN()) { chart = ChartView(context).apply { ids = listOf(item.id); fmt = item.fmt ?: fmt; estimate = item.kind == Kind.ESTIMATE }; addView(chart, lp(MATCH, WRAP)) }
    }
    return box to chart
}

/**
 * One reading. The name is always there in full. Its form is settled when it is made and never
 * changes with the value: name and value side by side, one above the other when the value is long,
 * or columns for several axes.
 */
@SuppressLint("ViewConstructor")
class RowView(c: Context, item: Item) : LinearLayout(c) {
    var item = item; private set
    private enum class Form { LINE, LONG, AXES }
    private val name = c.label(item.label, 16f)
    private val still = item.num.isNaN() && (item.value.length > 24 || '\n' in item.value)
    /** Text that may run over several lines, or a figure that has to stay on one. */
    private val value: TextView = if (still) c.label("", 16f, Kit.semi) else Fit(c, 16f, Kit.semi)
    private val form = when {
        item.axes != null -> Form.AXES
        still || value.paint.measureText(item.shown) > minOf(resources.displayMetrics.widthPixels, dp(640)) * 0.44f -> Form.LONG
        else -> Form.LINE
    }
    private val top = LinearLayout(c)
    private val badge = if (item.kind != Kind.PLAIN) TagView(c) else null
    private val mark: ImageView = c.icon(R.drawable.ic_alert).apply { scaleType = ImageView.ScaleType.FIT_CENTER; visibility = View.GONE }
    private var bar: BarView? = null
    private val cells = ArrayList<TextView>()
    private var more: LinearLayout? = null
    private var chart: ChartView? = null
    val opens = item.note != null || !item.num.isNaN()

    init {
        orientation = VERTICAL
        top.setPadding(dp(16), dp(13), dp(16), dp(13))
        top.minimumHeight = dp(30) + c.sp(22f)
        if (!item.bar.isNaN()) bar = BarView(c)
        when (form) {
            Form.LINE -> {
                top.gravity = Gravity.CENTER_VERTICAL
                top.addView(c.column(name) {
                    // Under the name, where it takes nothing from it
                    badge?.let { addView(it, lp(WRAP, WRAP, t = dp(6))) }
                    bar?.let { addView(it, lp(MATCH, dp(6), t = dp(9))) }
                }, lp(0, WRAP, 1f, r = dp(16)))
                top.addView(mark, lp(dp(18), dp(18), r = dp(6)))
                value.gravity = Gravity.END
                top.addView(value, lp(WRAP, WRAP))
            }
            Form.LONG -> {
                top.orientation = VERTICAL
                top.addView(name, lp(MATCH, WRAP))
                if (still) value.setLineSpacing(0f, 1.25f)
                top.addView(c.row(mark, value) { mark.layoutParams = lp(dp(18), dp(18), r = dp(6)); value.layoutParams = lp(0, WRAP, 1f) }, lp(MATCH, WRAP, t = dp(6)))
                badge?.let { top.addView(it, lp(WRAP, WRAP, t = dp(8))) }
                bar?.let { top.addView(it, lp(MATCH, dp(6), t = dp(9))) }
            }
            Form.AXES -> {
                top.orientation = VERTICAL
                top.addView(name, lp(MATCH, WRAP))
                for (three in item.axes!!.chunked(3)) top.addView(c.row {
                    for (k in 0 until 3) {
                        val a = three.getOrNull(k)
                        val v = Fit(c, 16f, Kit.semi)
                        if (a != null) cells += v
                        addView(c.column(c.label(a?.first.orEmpty(), 14f, Kit.regular, Kit.c.dim), v) { v.layoutParams = lp(MATCH, WRAP, t = dp(3)) }, lp(0, WRAP, 1f, r = dp(8)))
                    }
                }, lp(MATCH, WRAP, t = dp(9)))
                if (item.unit.isNotEmpty()) name.text = c.getString(R.string.in_unit, item.label, item.unit)
            }
        }
        addView(top, lp(MATCH, WRAP))
        bind(item)
        if (opens) { top.background = rippled(); top.setOnClickListener { toggle() }; top.accessibilityDelegate = AsButton }
        // Values are there to be copied into searches and messages
        top.setOnLongClickListener { (context as MainActivity).copy(this.item.label, this.item.shown); true }
    }

    fun bind(i: Item) {
        item = i
        if (form == Form.AXES) i.axes?.forEachIndexed { k, (_, v) -> cells.getOrNull(k)?.show(v) } else { name.show(i.label); put(i.shown) }
        val worry = i.level == Level.WARN || i.level == Level.BAD
        value.setTextColor(if (worry) Kit.c.of(i.level) else if (i.kind == Kind.ESTIMATE) Kit.c.estimate else Kit.c.ink)
        mark.visibility = if (worry) View.VISIBLE else View.GONE
        if (worry) mark.imageTintList = ColorStateList.valueOf(Kit.c.of(i.level))
        badge?.show(i.kind)
        bar?.share = i.bar
        top.contentDescription = "${i.label}: ${i.shown}" + if (i.kind == Kind.ESTIMATE) ", ${context.getString(R.string.tag_estimate)}" else ""
        chart?.let { it.fmt = i.fmt ?: it.fmt; it.invalidate() }
    }

    private fun put(s: String) {
        value.show(s)
        // Room once taken is kept: a name must not break differently because a figure lost a digit
        if (form == Form.LINE) { val w = Math.ceil(value.paint.measureText(s).toDouble()).toInt() + 1; if (w > value.minWidth) value.minWidth = w }
    }

    /** Keeps the line and says that there is no value at the moment. */
    fun blank() { if (form == Form.AXES) cells.forEach { it.show(GONE_VALUE) } else value.show(GONE_VALUE); mark.visibility = View.GONE; bar?.share = 0f }

    val isOpen get() = more?.visibility == View.VISIBLE

    fun toggle(on: Boolean = !isOpen) {
        if (on && more == null) context.details(item).let { (box, graph) -> more = box; chart = graph; addView(box, lp(MATCH, WRAP)) }
        more?.visibility = if (on) View.VISIBLE else View.GONE
        if (android.os.Build.VERSION.SDK_INT >= 30) top.stateDescription = context.getString(if (on) R.string.expanded else R.string.collapsed)
    }
}

/** An offer to see more, with what it takes. */
@SuppressLint("ViewConstructor")
class AskView(a: MainActivity, item: Item) : LinearLayout(a) {
    init {
        orientation = VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(16))
        addView(a.label(item.label, 16f, Kit.semi))
        addView(a.label(item.note.orEmpty(), 15f, Kit.regular, Kit.c.dim).apply { setLineSpacing(0f, 1.3f) }, lp(MATCH, WRAP, t = dp(5)))
        addView(a.button(if (item.ask == Ask.UNLOCK) R.string.show_how else R.string.allow) { a.ask(item.ask!!) }, lp(WRAP, WRAP, t = dp(12)))
    }
}

/** A number to be read from across the table: what it is, how much, and whether it is real. */
@SuppressLint("ViewConstructor")
class FigureView(c: Context, size: Float, tagged: Boolean) : LinearLayout(c) {
    private val name = c.label("", 14.5f, Kit.regular, Kit.c.dim)
    private val value = Fit(c, size, Kit.semi)
    private val tag = if (tagged) TagView(c) else null
    private var last = ""

    init {
        orientation = VERTICAL
        addView(name, lp(MATCH, WRAP))
        addView(value, lp(MATCH, WRAP, t = dp(4)))
        tag?.let { addView(it, lp(WRAP, WRAP, t = dp(6))) }
    }

    init { gravity = Gravity.BOTTOM }

    fun show(label: CharSequence, i: Item?) = show(label, i?.shown ?: GONE_VALUE, i?.level ?: Level.NONE, i?.kind ?: Kind.PLAIN)

    fun show(label: CharSequence, text: String, level: Level = Level.NONE, kind: Kind = Kind.PLAIN) {
        name.show(label)
        val worry = level == Level.WARN || level == Level.BAD
        val color = if (worry) Kit.c.of(level) else if (kind == Kind.ESTIMATE) Kit.c.estimate else Kit.c.ink
        val key = "$text$color"
        if (key != last) { last = key; value.setTextColor(color); value.text = Kit.figure(text, if (color == Kit.c.ink) Kit.c.dim else color) }
        tag?.show(kind)
        contentDescription = "$label: $text" + if (kind == Kind.ESTIMATE) ", ${context.getString(R.string.tag_estimate)}" else ""
    }
}
