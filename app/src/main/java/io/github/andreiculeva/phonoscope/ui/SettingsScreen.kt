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
        addView(a.card {
            val point = java.text.DecimalFormatSymbols.getInstance().decimalSeparator
            choice(this, R.string.set_refresh, listOf(500L to "0${point}5 s", 1000L to "1 s", 2000L to "2 s", 5000L to "5 s"), Settings.interval) { Settings.interval = it }
            choice(this, R.string.set_unit, listOf(false to "°C", true to "°F"), Settings.fahrenheit) { Settings.fahrenheit = it }
            choice(this, R.string.set_look, listOf(0 to a.getString(R.string.look_auto), 1 to a.getString(R.string.look_light), 2 to a.getString(R.string.look_dark)), Settings.look) { Settings.look = it; a.lookChanged() }
            setPadding(0, 0, 0, dp(16))
        }, side())
        addView(a.card {
            live = toggle(this, R.string.set_live, R.string.set_live_why, MonitorService.running) { on -> if (on) a.startMonitor() else MonitorService.stop(a) }
            toggle(this, R.string.set_awake, R.string.set_awake_why, Settings.awake) { Settings.awake = it; a.applyAwake() }
        }, side())

        addView(group(a.getString(R.string.set_more)))
        asks = a.card(); addView(asks, side())

        addView(group(a.getString(R.string.set_report)))
        addView(note(R.string.set_report_why, a.button(R.string.share) { a.shareReport() }), side())

        addView(group(a.getString(R.string.set_about)))
        addView(note(R.string.about, a.button(R.string.source) { a.open(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/andreiculeva/phonoscope"))) }), side())
        addView(words(a.getString(R.string.credits)))
    }

    private fun note(text: Int, button: View) = a.card {
        setPadding(dp(16), dp(16), dp(16), dp(16))
        addView(a.label(a.getString(text, BuildConfig.VERSION_NAME), 15f, Kit.regular, Kit.c.dim).apply { setLineSpacing(0f, 1.3f) })
        addView(button, lp(WRAP, WRAP, t = dp(12)))
    }

    private fun <T> choice(to: LinearLayout, title: Int, options: List<Pair<T, String>>, now: T, set: (T) -> Unit) {
        to.addView(a.label(a.getString(title), 16f).apply { setPadding(a.dp(16), a.dp(16), a.dp(16), a.dp(10)) })
        val cells = ArrayList<View>()
        to.addView(a.row {
            background = rounded(Kit.c.ground, dpf(10f))
            fun paint(k: Int) = cells.forEachIndexed { i, v ->
                val on = i == k
                v.isSelected = on
                v.background = rippled(if (on) rounded(Kit.c.accent, dpf(10f)) else null, dpf(10f))
                (v as android.widget.TextView).apply { setTextColor(if (on) Kit.c.onAccent else Kit.c.ink); typeface = if (on) Kit.semi else Kit.regular }
            }
            options.forEachIndexed { i, (v, name) ->
                val cell = a.label(name, 16f).apply { gravity = Gravity.CENTER; isFocusable = true; accessibilityDelegate = AsButton; setOnClickListener { if (!isSelected) { paint(i); set(v) } } }
                cell.minHeight = dp(48); cells += cell; addView(cell, lp(0, WRAP, 1f))
            }
            paint(options.indexOfFirst { it.first == now }.coerceAtLeast(0))
        }, lp(MATCH, WRAP, l = a.dp(16), r = a.dp(16)))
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
        to.line(a.row(a.column(a.label(a.getString(title), 16f), a.label(a.getString(why), 14.5f, Kit.regular, Kit.c.dim).apply { setPadding(0, dp(4), 0, 0); setLineSpacing(0f, 1.25f) }), s) {
            getChildAt(0).layoutParams = lp(0, WRAP, 1f, r = dp(16))
            setPadding(dp(16), dp(14), dp(16), dp(14)); background = rippled()
            setOnClickListener { s.toggle() }
        })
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
            asks.line(a.row {
                addView(a.icon(if (on) R.drawable.ic_check else R.drawable.ic_lock, if (on) Kit.c.accent else Kit.c.dim), lp(dp(24), dp(24), r = dp(16)))
                addView(a.column(a.label(a.getString(k.title), 16f), a.label(a.getString(k.why), 14.5f, Kit.regular, Kit.c.dim).apply { setPadding(0, dp(4), 0, 0); setLineSpacing(0f, 1.25f) }), lp(0, WRAP, 1f))
                setPadding(dp(16), dp(13), dp(16), dp(13)); minimumHeight = dp(56)
                contentDescription = a.getString(k.title) + ", " + a.getString(if (on) R.string.allowed else R.string.not_allowed)
                if (!on || k == Ask.UNLOCK) { background = rippled(); accessibilityDelegate = AsButton; setOnClickListener { a.ask(k) } }
            })
        }
    }
}
