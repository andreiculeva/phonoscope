package io.github.andreiculeva.phonoscope.ui

import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import io.github.andreiculeva.phonoscope.BuildConfig
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.MonitorService
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

class SettingsScreen(a: MainActivity) : Screen(a) {
    override val route = "settings"
    private lateinit var asks: LinearLayout
    private lateinit var live: Switch
    private var shape = ""

    override fun build(): View = page(bar(a.getString(R.string.settings))) {
        choice(this, R.string.set_refresh, listOf(500L to "0.5 s", 1000L to "1 s", 2000L to "2 s", 5000L to "5 s").map { it.first to it.second.replace('.', java.text.DecimalFormatSymbols.getInstance().decimalSeparator) }, Settings.interval) { Settings.interval = it }
        choice(this, R.string.set_unit, listOf(false to "°C", true to "°F"), Settings.fahrenheit) { Settings.fahrenheit = it }
        choice(this, R.string.set_look, listOf(0 to a.getString(R.string.look_auto), 1 to a.getString(R.string.look_light), 2 to a.getString(R.string.look_dark)), Settings.look) { Settings.look = it; a.lookChanged() }
        live = toggle(this, R.string.set_live, R.string.set_live_why, MonitorService.running) { on -> if (on) a.startMonitor() else MonitorService.stop(a) }
        toggle(this, R.string.set_awake, R.string.set_awake_why, Settings.awake) { Settings.awake = it; a.applyAwake() }

        addView(heading(a.getString(R.string.set_more)))
        addView(words(a.getString(R.string.set_more_why)), lp(MATCH, WRAP, b = dp(6)))
        asks = a.column(); addView(asks)

        addView(heading(a.getString(R.string.set_report)))
        addView(words(a.getString(R.string.set_report_why)))
        addView(a.button(R.string.share) { a.shareReport() }, lp(WRAP, WRAP, l = dp(20), t = dp(12)))

        addView(heading(a.getString(R.string.set_about)))
        addView(words(a.getString(R.string.about, BuildConfig.VERSION_NAME)))
        addView(a.row(a.button(R.string.source) { a.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/andreiculeva/phonoscope"))) }), lp(WRAP, WRAP, l = dp(20), t = dp(12)))
        addView(words(a.getString(R.string.credits)), lp(MATCH, WRAP, t = dp(16)))
    }

    private fun <T> choice(to: LinearLayout, title: Int, options: List<Pair<T, String>>, now: T, set: (T) -> Unit) {
        to.addView(heading(a.getString(title)))
        val cells = ArrayList<View>()
        to.addView(a.row {
            background = rounded(0, dpf(8f), dp(1), Kit.c.dim)
            fun paint(k: Int) = cells.forEachIndexed { i, v ->
                val on = i == k
                v.isSelected = on
                v.background = rippled(if (on) rounded(Kit.c.accent, dpf(8f)) else null, dpf(8f))
                (v as android.widget.TextView).apply { setTextColor(if (on) Kit.c.onAccent else Kit.c.ink); typeface = if (on) Kit.semi else Kit.regular }
            }
            options.forEachIndexed { i, (v, name) ->
                val cell = a.label(name, 16f).apply { gravity = Gravity.CENTER; isFocusable = true; accessibilityDelegate = AsButton; setOnClickListener { if (!isSelected) { paint(i); set(v) } } }
                cells += cell; addView(cell, lp(0, dp(48), 1f))
            }
            paint(options.indexOfFirst { it.first == now }.coerceAtLeast(0))
        }, lp(MATCH, WRAP, l = a.dp(20), t = a.dp(4), r = a.dp(20)))
    }

    private fun toggle(to: LinearLayout, title: Int, why: Int, on: Boolean, set: (Boolean) -> Unit): Switch {
        val s = Switch(a).apply {
            isChecked = on
            val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
            thumbTintList = android.content.res.ColorStateList(states, intArrayOf(Kit.c.accent, Kit.c.dim))
            trackTintList = android.content.res.ColorStateList(states, intArrayOf(Kit.c.accent and 0xFFFFFF or 0x66000000, Kit.c.dim and 0xFFFFFF or 0x55000000))
            contentDescription = a.getString(title)
            setOnCheckedChangeListener { _, v -> set(v) }
        }
        to.addView(a.row(a.column(a.label(a.getString(title), 17f, Kit.semi), a.label(a.getString(why), 15f, Kit.regular, Kit.c.dim).apply { setPadding(0, dp(3), 0, 0) }), s) {
            getChildAt(0).layoutParams = lp(0, WRAP, 1f, r = dp(16))
            setPadding(dp(20), dp(14), dp(20), dp(10)); background = rippled()
            setOnClickListener { s.toggle() }
        }, lp(MATCH, WRAP, t = a.dp(if (title == R.string.set_live) 18 else 0)))
        return s
    }

    override fun update() {
        if (live.isChecked != MonitorService.running && !MonitorService.starting) live.isChecked = MonitorService.running
        val now = Ask.entries.joinToString { "${it.granted(a)}" }
        if (now == shape) return
        shape = now
        asks.removeAllViews()
        for (k in Ask.entries) {
            if (k.permissions().isEmpty()) continue
            val on = k.granted(a)
            asks.addView(a.row {
                addView(a.icon(if (on) R.drawable.ic_check else R.drawable.ic_lock, if (on) Kit.c.accent else Kit.c.dim), lp(dp(24), dp(24), r = dp(16)))
                addView(a.column(a.label(a.getString(k.title), 17f, Kit.semi), a.label(a.getString(k.why), 15f, Kit.regular, Kit.c.dim).apply { setPadding(0, dp(3), 0, 0) }), lp(0, WRAP, 1f))
                setPadding(dp(20), dp(11), dp(20), dp(11)); minimumHeight = dp(56)
                contentDescription = a.getString(k.title) + ", " + a.getString(if (on) R.string.allowed else R.string.not_allowed)
                if (!on || k == Ask.UNLOCK) { background = rippled(); accessibilityDelegate = AsButton; setOnClickListener { a.ask(k) } }
            }, lp(MATCH, WRAP))
        }
    }
}
