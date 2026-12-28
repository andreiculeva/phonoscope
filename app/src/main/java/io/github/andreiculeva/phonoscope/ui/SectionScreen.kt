package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.LinearLayout
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

/** Everything about one part. [find] opens it at one reading, for someone coming from the search. */
class SectionScreen(a: MainActivity, private val section: Section, private var find: String? = null) : Screen(a) {
    override val route = "section:${section.name}"
    override val sections = setOf(section)
    private lateinit var head: LinearLayout
    private lateinit var body: Masonry
    private var keys: KeysView? = null
    private val rows = LinkedHashMap<String, RowView>()
    /** Every line this page has shown, in order. A line that was here once keeps its place. */
    private val seen = LinkedHashMap<String, ArrayList<Item>>()

    override fun build(): View = page(bar(a.text(section.title)), full = true) {
        head = a.column(); body = Masonry(a, a.frame.columns)
        addView(head); addView(body)
        addView(words(a.text(R.string.press_hint)), lp(MATCH, WRAP, t = dp(20)))
    }

    override fun update() {
        val groups = Engine.data[section] ?: return
        val items = groups.flatMap { it.items }.associateBy { it.id }
        val top = section.keys.filter { it in items || keys?.ids?.contains(it) == true }
        if (top.isNotEmpty() && keys?.ids != top) { head.removeAllViews(); keys = KeysView(a, top).also { head.addView(it, side()) } }
        keys?.update(items)

        if (merge(groups, items, top.toSet())) rebuild()
        for ((id, r) in rows) items[id]?.let { r.bind(it) } ?: r.blank()

        find?.let { id ->
            find = null
            if (id in top) { keys?.select(id); keys?.update(items); return }
            val r = rows[id] ?: return
            if (r.opens) r.toggle(true)
            scroll.post { var y = 0; var v: View = r; while (v !== scroll) { y += v.top; v = v.parent as View }; scroll.smoothScrollTo(0, (y - a.dp(90)).coerceAtLeast(0)) }
        }
    }

    /** Adds what is new at the place where it belongs. True when the page has to be laid out again. */
    private fun merge(groups: List<Group>, items: Map<String, Item>, top: Set<String>): Boolean {
        var changed = false
        for (g in groups) {
            val fresh = g.items.filter { it.id !in top }
            if (fresh.isEmpty()) continue
            val old = seen.getOrPut(g.title) { changed = true; ArrayList() }
            var at = 0
            for (i in fresh) { val k = old.indexOfFirst { it.id == i.id }; if (k >= 0) at = k + 1 else { old.add(at++, i); changed = true } }
        }
        // Offers leave when they are taken, and so does a line that moved up to the top
        for (l in seen.values) if (l.removeAll { (it.ask != null && it.id !in items) || it.id in top }) changed = true
        return changed
    }

    private fun rebuild() {
        val open = rows.filterValues { it.isOpen }.keys.toSet()
        body.removeAllViews(); rows.clear()
        for ((title, items) in seen) {
            if (items.isEmpty()) continue
            body.addView(block(title, a.card {
                for (i in items) line(if (i.ask != null) AskView(a, i) else RowView(a, i).also { r -> rows[i.id] = r; if (i.id in open) r.toggle(true) })
            }))
        }
    }
}

/** The numbers that matter most, and one graph for the one that is chosen. */
@SuppressLint("ViewConstructor")
class KeysView(private val a: MainActivity, val ids: List<String>) : LinearLayout(a) {
    private val figures = LinkedHashMap<String, FigureView>()
    private val chart = ChartView(a)
    private val note = a.label("", 15f, Kit.regular, Kit.c.dim).apply { setLineSpacing(0f, 1.3f) }
    private val pair = ids == listOf("net.down", "net.up")
    private var chosen = ""

    init {
        orientation = VERTICAL
        background = rounded(Kit.c.card, dpf(16f)); clipToOutline = true
        setPadding(dp(8), dp(8), dp(8), dp(16))
        val tagged = ids.any { it.startsWith("battery.") }
        val figuresBox = a.column()
        for (two in ids.chunked(2)) figuresBox.addView(a.row {
            gravity = android.view.Gravity.BOTTOM
            for (k in 0 until 2) {
                val id = two.getOrNull(k)
                if (id == null) { addView(View(a), lp(0, 1, 1f)); continue }
                val f = FigureView(a, 25f, tagged).apply { setPadding(dp(8), dp(8), dp(8), dp(10)); isFocusable = true; accessibilityDelegate = AsButton }
                figures[id] = f; addView(f, lp(0, MATCH, 1f))
                if (!pair) f.setOnClickListener { select(id); update(now) }
            }
        })
        val noteAt = lp(MATCH, WRAP, l = dp(8), t = dp(12), r = dp(8))
        if (a.frame.contentDp >= 700) {
            // Side by side, so that the graph gets the width and nothing is pushed off the screen
            figuresBox.addView(note, noteAt)
            chart.plotDp = 210
            addView(a.row(figuresBox, chart) { gravity = android.view.Gravity.TOP; figuresBox.layoutParams = lp(0, WRAP, 0.42f, r = dp(20)); chart.layoutParams = lp(0, WRAP, 0.58f, t = dp(10), r = dp(8)) }, lp(MATCH, WRAP))
        } else {
            addView(figuresBox); addView(chart, lp(MATCH, WRAP, l = dp(8), t = dp(12), r = dp(8))); addView(note, noteAt)
        }
        if (pair) chart.ids = ids
    }

    private var now: Map<String, Item> = emptyMap()

    fun select(id: String) {
        chosen = id
        for ((k, f) in figures) { f.isSelected = k == id; f.background = rippled(if (k == id && figures.size > 1) rounded(Kit.c.ground, dpf(10f)) else null, dpf(10f)) }
    }

    fun update(items: Map<String, Item>) {
        now = items
        for ((id, f) in figures) { val i = items[id]; if (i != null) names[id] = i.label; f.show(key(id), i) }
        if (!pair && chosen.isEmpty()) select(ids.firstOrNull { items[it]?.num?.isNaN() == false } ?: ids[0])
        val i = items[if (pair) ids[0] else chosen]
        note.show(i?.note.orEmpty()); note.visibility = if (i?.note == null) View.GONE else View.VISIBLE
        val plotted = pair || i == null || !i.num.isNaN()
        chart.visibility = if (plotted) View.VISIBLE else View.GONE
        if (!pair) chart.ids = listOf(chosen)
        if (pair) chart.names = ids.map { items[it]?.label.orEmpty() }
        i?.fmt?.let { chart.fmt = it }
        chart.estimate = i?.kind == Kind.ESTIMATE
        chart.invalidate()
    }

    /** With two lines on one graph, each name carries the colour of its line. */
    private fun key(id: String): CharSequence {
        val name = names[id].orEmpty()
        return if (!pair) name else SpannableString("●  $name").apply { setSpan(ForegroundColorSpan(if (id == ids[0]) Kit.c.trace else Kit.c.trace2), 0, 1, 0) }
    }

    private val names = HashMap<String, String>()
}
