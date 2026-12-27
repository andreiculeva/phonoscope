package io.github.andreiculeva.phonoscope.ui

import android.os.Build
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class HomeScreen(a: MainActivity) : Screen(a) {
    override val route = "home"
    private lateinit var headline: TextView
    private lateinit var findings: LinearLayout
    private lateinit var body: AnatomyView
    private val strips = ArrayList<StripBlock>()
    private val briefs = HashMap<Section, TextView>()
    private var shown = ""
    private val patchMonths = safe { ChronoUnit.MONTHS.between(LocalDate.parse(Build.VERSION.SECURITY_PATCH), LocalDate.now()).toInt() } ?: 0

    override fun build(): View {
        val bar = a.row(
            a.label(a.getString(R.string.app_name), 21f, Kit.bold).apply { layoutParams = lp(0, WRAP, 1f) },
            a.iconButton(R.drawable.ic_search, R.string.search) { a.push(SearchScreen(a)) },
            a.iconButton(R.drawable.ic_settings, R.string.settings) { a.push(SettingsScreen(a)) },
        ).apply { setPadding(a.dp(20), 0, a.dp(8), 0) }
        return page(bar) {
            headline = a.label("", 27f, Kit.semi).apply { setPadding(dp(20), dp(6), dp(20), 0) }
            findings = a.column { setPadding(0, dp(6), 0, 0) }
            body = AnatomyView(a) { a.push(SectionScreen(a, it)) }
            addView(headline); addView(findings); addView(body, lp(MATCH, WRAP, t = dp(18), b = dp(14)))
            for ((id, s, title) in STRIPS) StripBlock(a, id, false, title) { a.push(SectionScreen(a, s)) }.also { strips += it; addView(it, lp(MATCH, WRAP)) }
            addView(heading(a.getString(R.string.everything)).apply { setPadding(dp(20), dp(34), dp(20), dp(6)) })
            for (s in Section.entries) addView(line(s))
        }
    }

    private fun line(s: Section) = a.row {
        val brief = a.label("", 16f, Kit.semi).apply { gravity = android.view.Gravity.END; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        briefs[s] = brief
        addView(a.icon(s.icon, Kit.c.accent), lp(dp(24), dp(24), r = dp(16)))
        addView(a.label(a.getString(s.title), 18f), lp(WRAP, WRAP, r = dp(16)))
        addView(brief, lp(0, WRAP, 1f))
        setPadding(dp(20), dp(10), dp(20), dp(10))
        minimumHeight = dp(54)
        background = rippled(); accessibilityDelegate = AsButton
        setOnClickListener { a.push(SectionScreen(a, s)) }
    }

    override fun update() {
        val v = Engine.vitals
        val d = Diagnosis.of(a, v, patchMonths)
        headline.show(d.headline)
        val key = d.findings.joinToString("|") { it.text }
        if (key != shown) {
            shown = key
            findings.removeAllViews()
            for (f in d.findings) findings.addView(a.row {
                addView(a.icon(R.drawable.ic_alert, Kit.c.of(f.level)).apply { scaleType = android.widget.ImageView.ScaleType.FIT_CENTER }, lp(dp(20), dp(20), r = dp(12)))
                addView(a.label(f.text, 16.5f), lp(0, WRAP, 1f))
                setPadding(dp(20), dp(8), dp(20), dp(8)); minimumHeight = dp(48); background = rippled(); accessibilityDelegate = AsButton
                setOnClickListener { a.push(SectionScreen(a, f.section)) }
            })
        }
        body.update(v)
        val data = Engine.data
        strips.forEachIndexed { i, b -> val groups = data[STRIPS[i].second].orEmpty(); b.update { id -> groups.firstNotNullOfOrNull { g -> g.items.firstOrNull { it.id == id } } } }
        for ((s, t) in briefs) t.show(Engine.briefs[s].orEmpty())
    }

    private companion object {
        val STRIPS = listOf(Triple("battery.power", Section.BATTERY, 0), Triple("battery.temp", Section.BATTERY, 0), Triple("cpu.average", Section.PROCESSOR, R.string.home_cpu), Triple("memory.used", Section.MEMORY, R.string.home_memory), Triple("net.down+net.up", Section.NETWORK, 0))
    }
}
