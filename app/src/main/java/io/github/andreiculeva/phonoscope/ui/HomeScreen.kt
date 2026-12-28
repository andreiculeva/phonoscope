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
    private val charge = FigureView(a, 36f, false)
    private val power = FigureView(a, 36f, true)
    private val state = a.label("", 14.5f, Kit.regular, Kit.c.dim)
    private val level = BarView(a)
    private val temp = FigureView(a, 24f, false)
    private val remaining = FigureView(a, 24f, true)

    private val wide = a.frame.wide
    private val cpu = Part(a, Section.PROCESSOR, graph = wide); private val heat = Part(a, Section.HEAT, graph = wide)
    private val memory = Part(a, Section.MEMORY, graph = wide); private val storage = Part(a, Section.STORAGE)
    private val network = Part(a, Section.NETWORK, false, graph = wide); private val signal = Part(a, null, graph = wide)
    private val powerChart = ChartView(a).apply { ids = listOf("battery.power"); plotDp = 170; isEnabled = false }
    /** What there is to say about storage in the room where the others have a graph. */
    private val disk = List(3) { a.label("", 15f, Kit.semi).apply { gravity = Gravity.END } }
    private val briefs = HashMap<Section, TextView>()

    override fun build(): View {
        val bar = if (a.frame.sidebar) bar(a.text(R.string.overview)) else a.row(
            a.label(a.text(R.string.app_name), 22f, Kit.bold).apply { layoutParams = lp(0, WRAP, 1f) },
            a.iconButton(R.drawable.ic_search, R.string.search) { a.push(SearchScreen(a)) },
            a.iconButton(R.drawable.ic_settings, R.string.settings) { a.push(SettingsScreen(a)) },
        ).apply { setPadding(a.dp(20), 0, a.dp(8), 0) }
        for (p in listOf(cpu, heat, memory, storage, network, signal)) p.setOnClickListener { a.push(SectionScreen(a, p.section ?: if (Engine.vitals.onWifi) Section.NETWORK else Section.MOBILE)) }
        return page(bar, full = true) {
            findings = a.column()
            addView(findings, lp(MATCH, WRAP, b = dp(8)))
            addView(battery(), side())
            if (wide) dashboard() else addView(a.card { for (p in listOf(cpu, heat, memory, storage, network, signal)) line(p) }, side())
            if (!a.frame.sidebar) {
                addView(group(a.text(R.string.more)))
                addView(a.card { for (two in REST.chunked(a.frame.columns)) line(if (two.size == 1) more(two[0]) else a.row { for (s in two) addView(more(s), lp(0, WRAP, 1f)) }) }, side())
            }
        }
    }

    private fun battery(): View {
        val numbers = a.column {
            addView(pair(a.column(charge, state) { state.layoutParams = lp(MATCH, WRAP, t = dp(8)) }, power))
            addView(level, lp(MATCH, dp(10), t = dp(16), b = dp(18)))
            addView(pair(temp, remaining))
        }
        return a.card {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            if (a.frame.contentDp >= 700) addView(a.row(numbers, a.column(a.label(a.text(R.string.power_2min), 14.5f, Kit.regular, Kit.c.dim), powerChart) { powerChart.layoutParams = lp(MATCH, WRAP, t = dp(8)) }) {
                gravity = Gravity.CENTER_VERTICAL
                getChildAt(0).layoutParams = lp(0, WRAP, 0.44f, r = dp(28)); getChildAt(1).layoutParams = lp(0, WRAP, 0.56f)
            }) else addView(numbers)
            foreground = rippled(null, dpf(16f)); accessibilityDelegate = AsButton
            setOnClickListener { a.push(SectionScreen(a, Section.BATTERY)) }
        }
    }

    /** Six surfaces of one size, each with its last two minutes. */
    private fun Page.dashboard() {
        storage.addView(a.column {
            for ((k, id) in listOf(R.string.d_used, R.string.d_free, R.string.d_total).withIndex()) {
                if (k > 0) addView(a.divider(), lp(MATCH, maxOf(1, dp(1))))
                addView(a.row(a.label(a.text(id), 15f, Kit.regular, Kit.c.dim), disk[k]) { disk[k].layoutParams = lp(0, WRAP, 1f); minimumHeight = dp(42) })
            }
        }, lp(MATCH, WRAP, t = dp(10)))
        val across = if (a.frame.contentDp >= 860) 3 else 2
        for (parts in listOf(cpu, heat, memory, network, signal, storage).chunked(across)) addView(a.row {
            for (p in parts) {
                p.background = rounded(Kit.c.card, dpf(16f)); p.foreground = rippled(null, dpf(16f)); p.clipToOutline = true
                addView(p, lp(0, MATCH, 1f, l = dp(8), r = dp(8)))
            }
        }, lp(MATCH, WRAP, l = dp(8), t = dp(4), r = dp(8), b = dp(12)))
    }

    private fun pair(x: View, y: View) = a.row(x, y) { gravity = Gravity.TOP; x.layoutParams = lp(0, WRAP, 1f, r = dp(6)); y.layoutParams = lp(0, WRAP, 1f, l = dp(6)) }

    private fun more(s: Section) = a.row {
        val brief = a.label(" ", 14.5f, Kit.regular, Kit.c.dim)
        briefs[s] = brief
        addView(a.icon(s.icon, Kit.c.accent), lp(dp(24), dp(24), r = dp(16)))
        addView(a.column(a.label(a.text(s.title), 16f), brief) { brief.layoutParams = lp(MATCH, WRAP, t = dp(4)) }, lp(0, WRAP, 1f))
        setPadding(dp(16), dp(12), dp(16), dp(13))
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
        battery["battery.level"].let { charge.show(a.text(R.string.sec_battery), it) }
        battery["battery.power"].let { power.show(a.text(if (it != null && (if (it.num.isNaN()) v.charging else it.num > 0)) R.string.short_in else R.string.short_out), it) }
        // Beside "Charging" the charger is the news, otherwise the state is
        battery[if (v.charging) "battery.plug" else "battery.status"]?.let { state.show(it.value) }
        battery["battery.temp"].let { temp.show(a.text(R.string.temperature), it) }
        battery["battery.left"].let { remaining.show(a.text(if (v.plugged) R.string.short_full else R.string.short_left), it) }
        level.share = v.level / 100
        level.color = if (v.level <= 15 && !v.plugged) Kit.c.bad else Kit.c.trace

        val top = v.coreMax.maxOrNull() ?: 0f
        if (v.cpuGhz.isNaN()) cpu.show(a.resources.getQuantityString(R.plurals.p_brief, v.coreMax.size, v.coreMax.size), a.text(R.string.clock_hidden), Float.NaN)
        else cpu.show(Units.ghz(v.cpuGhz), a.text(R.string.cores_up_to, v.coreMax.size, Units.mhz(top)), if (top > 0) v.cpuGhz * 1000 / top else 0f)
        when {
            !v.hottest.isNaN() -> heat.show(Units.temp(v.hottest), a.text(R.string.hottest, v.hottestName), v.hottest / 100, if (v.thermalStatus >= 3) Level.BAD else if (v.thermalStatus > 0) Level.WARN else Level.NONE)
            v.headroom >= 0 -> heat.show(Units.percent(v.headroom * 100), a.text(R.string.of_heat_limit), v.headroom, if (v.headroom >= 1) Level.BAD else if (v.headroom > .85f) Level.WARN else Level.NONE)
            else -> heat.show(Units.temp(v.batteryTemp), a.text(R.string.sec_battery), v.batteryTemp / 100, BatteryProbe.tempLevel(v.batteryTemp))
        }
        if (v.memTotal > 0) memory.show(Units.mem(v.memUsed), a.text(R.string.used_of, Units.mem(v.memTotal)), v.memUsed.toFloat() / v.memTotal, if (v.memLow) Level.BAD else Level.NONE)
        if (v.diskTotal > 0) { val free = v.diskTotal - v.diskUsed; storage.show(Units.disk(free), a.text(R.string.free_of, Units.disk(v.diskTotal)), v.diskUsed.toFloat() / v.diskTotal, if (free < v.diskTotal / 20) Level.BAD else if (free < v.diskTotal / 10) Level.WARN else Level.NONE) }
        network.show(if (v.down.isNaN()) GONE_VALUE else Units.rate(v.down), a.text(R.string.upload, if (v.up.isNaN()) GONE_VALUE else Units.rate(v.up)), Float.NaN)
        val words = listOf(R.string.q0, R.string.q1, R.string.q2, R.string.q3, R.string.q4)
        signal.show(if (v.signalDbm < 0) "${Units.f(v.signalDbm.toFloat())} dBm" else GONE_VALUE, if (v.signalLevel >= 0) "${v.networkName}, ${a.text(words[v.signalLevel.coerceIn(0, 4)])}" else v.networkName, v.signalLevel / 4f)
        if (wide) graphs(data, v, battery["battery.power"])
        for ((s, t) in briefs) t.show(Engine.briefs[s].orEmpty())
    }

    private fun graphs(data: Map<Section, List<Group>>, v: Vitals, power: Item?) {
        fun plot(p: Part, s: Section, vararg ids: String) {
            val items = data[s].orEmpty().flatMap { it.items }
            p.plot(ids.toList(), ids.map { id -> items.firstOrNull { it.id == id } })
        }
        powerChart.estimate = power?.kind == Kind.ESTIMATE; power?.fmt?.let { powerChart.fmt = it }; powerChart.invalidate()
        plot(cpu, Section.PROCESSOR, "cpu.average"); plot(memory, Section.MEMORY, "memory.used"); plot(network, Section.NETWORK, "net.down", "net.up")
        plot(heat, Section.HEAT, if (!v.hottest.isNaN()) "heat.hottest" else if (v.headroom >= 0) "heat.headroom" else "heat.battery")
        signal.plot(listOf("signal"), listOf(null)) { "${Units.f(it)} dBm" }
        if (v.diskTotal > 0) listOf(v.diskUsed, v.diskTotal - v.diskUsed, v.diskTotal).forEachIndexed { k, b -> disk[k].show(Units.disk(b)) }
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

/** One part of the phone: its name and figure, a line about it, and how full it is. */
@SuppressLint("ViewConstructor")
class Part(c: Context, val section: Section?, barred: Boolean = true, graph: Boolean = false) : LinearLayout(c) {
    private val chart = if (graph) ChartView(c).apply { plotDp = 110; isEnabled = false } else null
    private val title = c.text(section?.title ?: R.string.c_signal)
    private val name = c.label(title, 16f)
    private val figure = Fit(c, 22f, Kit.semi).apply { gravity = Gravity.END }
    private val sub = c.label(" ", 14.5f, Kit.regular, Kit.c.dim)
    private val bar = if (barred) BarView(c) else null
    private var last = ""

    init {
        orientation = VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(16))
        background = rippled(); accessibilityDelegate = AsButton
        // The name takes what it needs and the figure fits into the rest
        addView(c.row(name, figure) { figure.layoutParams = lp(0, WRAP, 1f, l = dp(12)) }, lp(MATCH, WRAP))
        addView(sub, lp(MATCH, WRAP, t = dp(5)))
        bar?.let { addView(it, lp(MATCH, dp(6), t = dp(11))) }
        // Without a bar the graph keeps the height it has beside the others
        chart?.let { addView(it, lp(MATCH, WRAP, t = dp(if (barred) 14 else 31))) }
        show(GONE_VALUE, " ", 0f)
    }

    fun plot(ids: List<String>, items: List<Item?>, fmt: ((Float) -> String)? = null) = chart?.run {
        visibility = if (ids.any { History.ring(it).size() > 0 }) View.VISIBLE else View.INVISIBLE
        this.ids = ids
        names = if (ids.size > 1) items.map { it?.label.orEmpty() } else emptyList()
        (fmt ?: items.firstNotNullOfOrNull { it?.fmt })?.let { this.fmt = it }
        invalidate()
    }

    fun show(value: String, below: String, share: Float, level: Level = Level.NONE) {
        val worry = level == Level.WARN || level == Level.BAD
        val color = if (worry) Kit.c.of(level) else Kit.c.ink
        if ("$value$color" != last) { last = "$value$color"; figure.setTextColor(color); figure.text = Kit.figure(value, if (worry) color else Kit.c.dim) }
        sub.show(below)
        bar?.let { it.visibility = if (share.isNaN()) View.GONE else View.VISIBLE; it.share = share; it.color = if (worry) Kit.c.of(level) else Kit.c.trace }
        contentDescription = "$title: $value, $below"
    }
}
