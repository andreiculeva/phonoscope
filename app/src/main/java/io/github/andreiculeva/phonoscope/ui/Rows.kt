package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

/** A reading. Pressing it opens what it means, and its last two minutes. */
@SuppressLint("ViewConstructor")
class RowView(c: Context, item: Item, private val tail: Boolean = false) : LinearLayout(c) {
    var item = item; private set
    private val name = c.label(item.label, 16f, Kit.regular, Kit.c.dim)
    private val value = c.label("", 17f, Kit.semi)
    private val mark: ImageView = c.icon(R.drawable.ic_alert).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val top = LinearLayout(c)
    private var more: LinearLayout? = null
    private var note: TextView? = null
    private var strip: StripView? = null
    private var stacked: Boolean? = null
    val opens get() = item.note != null || !item.num.isNaN()

    init {
        orientation = VERTICAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.minimumHeight = dp(46)
        top.setPadding(dp(20), dp(9), dp(20), dp(9))
        addView(top, lp(MATCH, WRAP))
        bind(item)
        if (opens) {
            top.background = rippled()
            top.setOnClickListener { toggle() }
            top.accessibilityDelegate = AsButton
        }
        // Values are there to be copied into searches and messages
        top.setOnLongClickListener { (context as MainActivity).copy(this.item.label, this.item.value); true }
    }

    fun bind(i: Item) {
        item = i
        // Long answers get a line of their own instead of a thin column
        val s = !tail && (i.value.length > 30 || i.value.contains('\n') || i.label.length + i.value.length > 46)
        if (s != stacked) arrange(s)
        name.show(i.label); value.show(i.value)
        val worry = i.level == Level.WARN || i.level == Level.BAD
        mark.visibility = if (worry) View.VISIBLE else View.GONE
        if (worry) mark.imageTintList = android.content.res.ColorStateList.valueOf(Kit.c.of(i.level))
        top.contentDescription = "${i.label}: ${i.value}"
        note?.show(i.note.orEmpty())
        strip?.let { it.fmt = i.fmt ?: it.fmt; it.invalidate() }
    }

    private fun arrange(s: Boolean) {
        stacked = s
        top.removeAllViews(); (mark.parent as? LinearLayout)?.removeAllViews(); (name.parent as? LinearLayout)?.removeAllViews(); (value.parent as? LinearLayout)?.removeAllViews()
        top.orientation = if (s) VERTICAL else HORIZONTAL
        top.gravity = if (s) Gravity.START else Gravity.CENTER_VERTICAL
        value.gravity = if (s) Gravity.START else Gravity.END
        if (s) {
            top.addView(name, lp(MATCH, WRAP)); top.addView(context.row(mark, value) { mark.layoutParams = lp(dp(18), dp(18), r = dp(6)) }, lp(MATCH, WRAP, t = dp(4)))
        } else {
            top.addView(name, lp(0, WRAP, 1f, r = dp(16))); top.addView(mark, lp(dp(18), dp(18), r = dp(6))); top.addView(value, lp(WRAP, WRAP))
        }
    }

    val isOpen get() = more?.visibility == View.VISIBLE

    fun toggle(on: Boolean = !isOpen) {
        if (on && more == null) more = context.column {
            item.note?.let { t -> note = context.label(t, 15f, Kit.regular, Kit.c.ink).apply { setLineSpacing(0f, 1.28f); setPadding(dp(20), 0, dp(20), dp(12)) }; addView(note) }
            if (!item.num.isNaN()) { strip = StripView(context, true).apply { ids = listOf(item.id); fmt = item.fmt ?: fmt }; addView(strip, lp(MATCH, dp(120))); addView(context.label(context.getString(R.string.strip_hint), 13f, Kit.regular, Kit.c.dim).apply { setPadding(dp(20), dp(6), dp(20), dp(12)) }) }
        }.also { addView(it, lp(MATCH, WRAP)) }
        more?.visibility = if (on) View.VISIBLE else View.GONE
        name.setTextColor(if (on) Kit.c.ink else Kit.c.dim)
        top.stateDescriptionCompat(context.getString(if (on) R.string.expanded else R.string.collapsed))
    }

    private fun View.stateDescriptionCompat(s: String) { if (android.os.Build.VERSION.SDK_INT >= 30) stateDescription = s }
}

/** An offer to see more, with what it takes. */
@SuppressLint("ViewConstructor")
class AskView(a: MainActivity, item: Item) : LinearLayout(a) {
    init {
        orientation = VERTICAL
        setPadding(dp(20), dp(10), dp(20), dp(10))
        addView(a.label(item.label, 16f, Kit.semi))
        addView(a.label(item.note.orEmpty(), 15f, Kit.regular, Kit.c.dim).apply { setLineSpacing(0f, 1.28f) }, lp(MATCH, WRAP, t = dp(4)))
        addView(a.button(if (item.ask == Ask.UNLOCK) R.string.show_how else R.string.allow) { a.ask(item.ask!!) }, lp(WRAP, WRAP, t = dp(12)))
    }
}

/** A titled graph. */
@SuppressLint("ViewConstructor")
class StripBlock(c: Context, id: String, big: Boolean, private val title: Int = 0, onClick: (() -> Unit)?) : LinearLayout(c) {
    private val ids = id.split("+")
    private val name = c.label("", if (big) 17f else 16f, Kit.regular, Kit.c.dim)
    private val value = c.label("", if (big) 46f else 28f, Kit.figures)
    private val strip = StripView(c, onClick == null)
    private val keys = ArrayList<TextView>()

    init {
        orientation = VERTICAL
        strip.ids = ids
        when (ids[0]) {
            "battery.power" -> { strip.zero = true; strip.least = 1f }
            "battery.temp", "heat.battery", "heat.hottest" -> strip.least = 2f
            "net.down" -> { strip.zero = true; strip.least = 20_000f }
            "cpu.average" -> strip.least = 400f
            "memory.used" -> strip.least = 1.5e8f
            "mobile.dbm" -> strip.least = 10f
        }
        if (ids.size == 1) {
            addView(if (big) c.column(name, value) { setPadding(dp(20), dp(14), dp(20), dp(8)) }
                else c.row(name, value) { name.layoutParams = lp(0, WRAP, 1f); setPadding(dp(20), dp(12), dp(20), dp(8)) })
        } else addView(c.row {
            // Two lines need a key: the dot has the colour, the words say what it is
            setPadding(dp(20), dp(12), dp(20), dp(8))
            for (k in ids.indices) {
                val label = c.label("", 16f, Kit.regular, Kit.c.dim); val v = c.label("", if (big) 34f else 28f, Kit.figures)
                val dot = View(c).apply { background = rounded(if (k == 0) Kit.c.trace else Kit.c.trace2, dpf(5f)) }
                addView(c.column(c.row(dot, label) { dot.layoutParams = lp(dp(10), dp(10), r = dp(7)) }, v) { v.layoutParams = lp(WRAP, WRAP, t = dp(2)) }, lp(0, WRAP, 1f))
                keys += label; keys += v
            }
        })
        addView(strip, lp(MATCH, dp(if (big) 132 else 84)))
        if (onClick != null) { background = rippled(); setOnClickListener { onClick() }; accessibilityDelegate = AsButton }
    }

    fun update(find: (String) -> Item?) {
        val items = ids.map { find(it) }
        visibility = if (items.all { it == null }) View.GONE else View.VISIBLE
        if (ids.size == 1) items[0]?.let { name.show(if (title != 0) context.getString(title) else it.label); value.show(it.value); it.fmt?.let { f -> strip.fmt = f } }
        else items.forEachIndexed { k, i -> if (i != null) { keys[k * 2].show(i.label); keys[k * 2 + 1].show(i.value); i.fmt?.let { f -> strip.fmt = f } } }
        strip.names = if (ids.size > 1) items.map { it?.label.orEmpty() } else emptyList()
        strip.invalidate()
    }
}
