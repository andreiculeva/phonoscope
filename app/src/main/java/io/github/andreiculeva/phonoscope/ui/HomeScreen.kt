package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import io.github.andreiculeva.phonoscope.probes.BatteryProbe
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class HomeScreen(a: MainActivity) : Screen(a) {
    override val route = "home"
    private lateinit var findings: LinearLayout
    private var shown = ""
    private val patchMonths = safe { ChronoUnit.MONTHS.between(LocalDate.parse(Build.VERSION.SECURITY_PATCH), LocalDate.now()).toInt() } ?: 0

    // The battery
    private val charge = FigureView(a, 40f, false)
    private val power = FigureView(a, 40f, true)
    private val state = a.label("", 14.5f, Kit.regular, Kit.c.dim).oneLine()
    private val level = BarView(a)
    private val temp = FigureView(a, 25f, false)
    private val remaining = FigureView(a, 25f, true)

    private val cpu = Tile(a, R.string.sec_processor, true); private val heat = Tile(a, R.string.sec_heat, true)
    private val memory = Tile(a, R.string.sec_memory, true); private val storage = Tile(a, R.string.sec_storage, true)
    private val network = Tile(a, R.string.sec_network, false); private val signal = Tile(a, R.string.c_signal, true)
    private val briefs = HashMap<Section, TextView>()

    override fun build(): View {
        val bar = a.row(
            a.label(a.getString(R.string.app_name), 22f, Kit.bold).apply { layoutParams = lp(0, WRAP, 1f) },
            a.iconButton(R.drawable.ic_search, R.string.search) { a.push(SearchScreen(a)) },
            a.iconButton(R.drawable.ic_settings, R.string.settings) { a.push(SettingsScreen(a)) },
        ).apply { setPadding(a.dp(20), 0, a.dp(8), 0) }
        return page(bar) {
            findings = a.column()
            addView(findings, lp(MATCH, WRAP, b = dp(8)))
            addView(a.card {
                setPadding(dp(16), dp(16), dp(16), dp(16))
                addView(pair(a.column(charge, state) { state.layoutParams = lp(MATCH, WRAP, t = dp(8)) }, power))
                addView(level, lp(MATCH, dp(10), t = dp(16), b = dp(18)))
                addView(pair(temp, remaining))
                foreground = rippled(null, dpf(16f)); accessibilityDelegate = AsButton
                setOnClickListener { a.push(SectionScreen(a, Section.BATTERY)) }
            }, side())
            for ((x, y) in listOf((cpu to Section.PROCESSOR) to (heat to Section.HEAT), (memory to Section.MEMORY) to (storage to Section.STORAGE), (network to Section.NETWORK) to (signal to null)))
                addView(a.row {
                    for ((k, t) in listOf(x, y).withIndex()) {
                        t.first.setOnClickListener { a.push(SectionScreen(a, t.second ?: if (Engine.vitals.onWifi) Section.NETWORK else Section.MOBILE)) }
                        addView(t.first, lp(0, WRAP, 1f, l = if (k == 1) dp(6) else 0, r = if (k == 0) dp(6) else 0))
                    }
                }, side())
            addView(group(a.getString(R.string.more)))
            addView(a.card { for (s in REST) line(more(s)) }, side())
        }
    }

    private fun pair(x: View, y: View) = a.row(x, y) { gravity = Gravity.TOP; x.layoutParams = lp(0, WRAP, 1f, r = dp(6)); y.layoutParams = lp(0, WRAP, 1f, l = dp(6)) }

    private fun more(s: Section) = a.row {
        val brief = a.label("", 16f, Kit.semi).oneLine().apply { gravity = Gravity.END }
        briefs[s] = brief
        addView(a.icon(s.icon, Kit.c.accent), lp(dp(24), dp(24), r = dp(14)))
        addView(a.label(a.getString(s.title), 16f).oneLine(), lp(WRAP, WRAP, r = dp(16)))
        addView(brief, lp(0, WRAP, 1f))
        setPadding(dp(16), 0, dp(16), 0)
        minimumHeight = dp(34) + a.sp(22f)
        background = rippled(); accessibilityDelegate = AsButton
        setOnClickListener { a.push(SectionScreen(a, s)) }
    }

    override fun update() {
        val v = Engine.vitals; val data = Engine.data
        val ready = !v.batteryTemp.isNaN()
        val d = Diagnosis.of(a, v, patchMonths)
        val key = d.headline + d.findings.joinToString("|") { it.text }
        if (key != shown) { shown = key; tell(d, ready) }

        val battery = data[Section.BATTERY].orEmpty().flatMap { it.items }.associateBy { it.id }
        battery["battery.level"].let { charge.show(a.getString(R.string.sec_battery), it) }
        battery["battery.power"].let { power.show(it?.label ?: a.getString(R.string.b_speed_out), it) }
        battery["battery.status"]?.let { state.show(it.value) }
        battery["battery.temp"].let { temp.show(a.getString(R.string.temperature), it) }
        battery["battery.left"].let { remaining.show(it?.label ?: a.getString(R.string.b_to_empty), it) }
        level.share = v.level / 100
        level.color = if (v.level <= 15 && !v.plugged) Kit.c.bad else Kit.c.trace

        val top = v.coreMax.maxOrNull() ?: 0f
        if (v.cpuGhz.isNaN()) cpu.show(a.resources.getQuantityString(R.plurals.p_brief, v.coreMax.size, v.coreMax.size), a.getString(R.string.clock_hidden), 0f)
        else cpu.show(Units.ghz(v.cpuGhz), a.getString(R.string.cores_up_to, v.coreMax.size, Units.mhz(top)), if (top > 0) v.cpuGhz * 1000 / top else 0f)
        when {
            !v.hottest.isNaN() -> heat.show(Units.temp(v.hottest), a.getString(R.string.hottest, v.hottestName), v.hottest / 100, if (v.thermalStatus >= 3) Level.BAD else if (v.thermalStatus > 0) Level.WARN else Level.NONE)
            v.headroom >= 0 -> heat.show(Units.percent(v.headroom * 100), a.getString(R.string.of_heat_limit), v.headroom, if (v.headroom >= 1) Level.BAD else if (v.headroom > .85f) Level.WARN else Level.NONE)
            else -> heat.show(Units.temp(v.batteryTemp), a.getString(R.string.sec_battery), v.batteryTemp / 100, BatteryProbe.tempLevel(v.batteryTemp))
        }
        if (v.memTotal > 0) memory.show(Units.mem(v.memUsed), a.getString(R.string.used_of, Units.mem(v.memTotal)), v.memUsed.toFloat() / v.memTotal, if (v.memLow) Level.BAD else Level.NONE)
        if (v.diskTotal > 0) { val free = v.diskTotal - v.diskUsed; storage.show(Units.disk(free), a.getString(R.string.free_of, Units.disk(v.diskTotal)), v.diskUsed.toFloat() / v.diskTotal, if (free < v.diskTotal / 20) Level.BAD else if (free < v.diskTotal / 10) Level.WARN else Level.NONE) }
        network.show(if (v.down.isNaN()) GONE_VALUE else Units.rate(v.down), a.getString(R.string.upload, if (v.up.isNaN()) GONE_VALUE else Units.rate(v.up)), Float.NaN)
        val words = listOf(R.string.q0, R.string.q1, R.string.q2, R.string.q3, R.string.q4)
        signal.show(if (v.signalDbm < 0) "${Units.f(v.signalDbm.toFloat())} dBm" else GONE_VALUE, if (v.signalLevel >= 0) "${v.networkName}, ${a.getString(words[v.signalLevel.coerceIn(0, 4)])}" else v.networkName, v.signalLevel / 4f)
        for ((s, t) in briefs) t.show(Engine.briefs[s].orEmpty())
    }

    /** One calm line when all is well, otherwise a line for each thing that is not. */
    private fun tell(d: Diagnosis, ready: Boolean) {
        findings.removeAllViews()
        if (d.findings.isEmpty()) {
            findings.addView(a.row(a.icon(R.drawable.ic_check, if (ready) Kit.c.accent else Kit.c.line), a.label(d.headline, 16f)) {
                getChildAt(0).layoutParams = lp(dp(22), dp(22), r = dp(10)); setPadding(dp(20), dp(6), dp(20), dp(8)); minimumHeight = dp(40)
            })
        } else findings.addView(a.card {
            for (f in d.findings) line(a.row {
                addView(a.icon(R.drawable.ic_alert, Kit.c.of(f.level)).apply { scaleType = android.widget.ImageView.ScaleType.FIT_CENTER }, lp(dp(22), dp(22), r = dp(12)))
                addView(a.label(f.text, 15.5f).apply { setLineSpacing(0f, 1.25f) }, lp(0, WRAP, 1f))
                setPadding(dp(16), dp(12), dp(16), dp(12)); minimumHeight = dp(52); background = rippled(); accessibilityDelegate = AsButton
                setOnClickListener { a.push(SectionScreen(a, f.section)) }
            })
        }, side())
    }

    private companion object { val REST = listOf(Section.MOBILE, Section.SENSORS, Section.DISPLAY, Section.CAMERA, Section.SOUND, Section.BLUETOOTH, Section.LOCATION, Section.SYSTEM) }
}

/** One part of the phone in three lines and a bar, always the same size. */
@SuppressLint("ViewConstructor")
class Tile(c: Context, title: Int, barred: Boolean) : LinearLayout(c) {
    private val figure = FigureView(c, 25f, false)
    private val sub = c.label(" ", 14f, Kit.regular, Kit.c.dim).oneLine()
    private val bar = BarView(c).apply { visibility = if (barred) View.VISIBLE else View.INVISIBLE }
    private val title = c.getString(title)

    init {
        orientation = VERTICAL
        background = rounded(Kit.c.card, dpf(16f)); clipToOutline = true
        foreground = rippled(null, dpf(16f)); accessibilityDelegate = AsButton
        setPadding(dp(16), dp(14), dp(16), dp(16))
        addView(figure, lp(MATCH, WRAP)); addView(sub, lp(MATCH, WRAP, t = dp(5))); addView(bar, lp(MATCH, dp(6), t = dp(11)))
        figure.show(this.title, GONE_VALUE)
    }

    fun show(value: String, below: String, share: Float, level: Level = Level.NONE) {
        figure.show(title, value, level); sub.show(below)
        bar.share = share; bar.color = if (level == Level.WARN || level == Level.BAD) Kit.c.of(level) else Kit.c.trace
        contentDescription = "$title: $value, $below"
    }
}
