package io.github.andreiculeva.phonoscope.ui

import android.view.View
import android.widget.LinearLayout
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

/** Everything about one part. [find] opens it at one reading, for someone coming from the search. */
class SectionScreen(a: MainActivity, private val section: Section, private var find: String? = null) : Screen(a) {
    override val route = "section:${section.name}"
    override val sections = setOf(section)
    private lateinit var body: LinearLayout
    private val strips = ArrayList<StripBlock>()
    private val rows = LinkedHashMap<String, RowView>()
    private var shape = ""

    override fun build(): View = page(bar(a.getString(section.title))) {
        for (id in section.strips) StripBlock(a, id, true, onClick = null).also { it.visibility = View.GONE; strips += it; addView(it, lp(MATCH, WRAP, b = dp(8))) }
        body = a.column()
        addView(body, lp(MATCH, WRAP))
    }

    override fun update() {
        val groups = Engine.data[section] ?: return
        val items = groups.flatMap { it.items }.associateBy { it.id }
        strips.forEach { b -> b.update { items[it] } }
        val now = groups.joinToString("\n") { g -> g.title + g.items.joinToString(",") { it.id } }
        if (now != shape) rebuild(groups, now) else for ((id, r) in rows) items[id]?.let { r.bind(it) }
        find?.let { id ->
            find = null
            val r = rows[id] ?: return
            if (r.opens) r.toggle(true)
            scroll.post { var y = 0; var v: View = r; while (v !== scroll) { y += v.top; v = v.parent as View }; scroll.smoothScrollTo(0, (y - a.dp(90)).coerceAtLeast(0)) }
        }
    }

    private fun rebuild(groups: List<Group>, now: String) {
        val open = rows.filterValues { it.isOpen }.keys.toSet()
        shape = now
        body.removeAllViews(); rows.clear()
        for (g in groups) {
            body.addView(heading(g.title))
            for (i in g.items) {
                if (i.ask != null) { body.addView(AskView(a, i)); continue }
                val r = RowView(a, i)
                if (i.id in open) r.toggle(true)
                rows[i.id] = r; body.addView(r, lp(MATCH, WRAP))
            }
        }
    }
}
