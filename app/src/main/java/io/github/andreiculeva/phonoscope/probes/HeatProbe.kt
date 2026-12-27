package io.github.andreiculeva.phonoscope.probes

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

class HeatProbe(c: Context) : Probe(c) {
    /** What a temperature belongs to, in the order the groups are shown. */
    enum class Part(val title: Int) {
        SKIN(R.string.h_skin), CPU(R.string.h_cpu), GPU(R.string.h_gpu), NPU(R.string.h_npu), BATTERY(R.string.h_battery), CHARGER(R.string.h_charger),
        MODEM(R.string.h_modem), DISPLAY(R.string.h_display), CAMERA(R.string.h_camera), OTHER(R.string.h_other)
    }

    class Temp(val name: String, val part: Part, val celsius: Float, val status: Int = 0)

    private val pm = c.getSystemService(PowerManager::class.java)
    private val thermal = Dump("thermalservice", emptyArray(), 2000)
    private var zones: List<Pair<String, String>>? = null // Path of the value, name
    private var headroom = Float.NaN
    private var headroomAt = 0L
    private var status = -1
    private var hottest: Temp? = null
    private var battery = Float.NaN

    override fun reset() { zones = null; thermal.clear(); super.reset() }

    override fun Out.fill() {
        val now = SystemClock.elapsedRealtime()
        status = safe { pm.currentThermalStatus } ?: -1
        battery = (c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        // Android refuses to answer this one more often
        if (Build.VERSION.SDK_INT >= 30 && now - headroomAt > 10_000) { headroomAt = now; headroom = safe { pm.getThermalHeadroom(0) } ?: Float.NaN }

        val unlocked = Ask.UNLOCK.granted(c)
        if (unlocked) thermal.refresh(now)
        val lines = thermal.lines // Filled from another thread, so it is looked at once
        val report = if (unlocked) ThermalReport.parse(lines) else ThermalReport.EMPTY
        // The report names its sensors for people, the kernel does not, so it goes first
        val temps = report.temps + zoneTemps()
        hottest = if (temps.isEmpty()) null else (temps.filter { it.part != Part.OTHER } + Temp(s(R.string.h_battery), Part.BATTERY, battery)).maxByOrNull { it.celsius }

        group(R.string.g_now) {
            add(Item("heat.status", s(R.string.h_status), statusName(status), level = when { status < 0 -> Level.NONE; status == 0 -> Level.GOOD; status <= 2 -> Level.WARN; else -> Level.BAD }, note = s(R.string.h_status_note)))
            num("heat.battery", R.string.h_battery_now, battery, R.string.b_temp_note, BatteryProbe.tempLevel(battery)) { Units.temp(it) }
            hottest?.let { t -> num("heat.hottest", s(R.string.h_hottest), t.celsius, s(R.string.h_hottest_note, t.name)) { Units.temp(it) } }
            num("heat.headroom", R.string.h_headroom, headroom.takeIf { it >= 0 }?.times(100), R.string.h_headroom_note,
                if (headroom >= 1) Level.BAD else if (headroom >= 0.85f) Level.WARN else Level.NONE) { Units.percent(it) }
        }
        if (!unlocked) group(R.string.g_more_temps) { ask(Ask.UNLOCK) }
        for (part in Part.entries) {
            val of = temps.filter { it.part == part }
            if (of.isNotEmpty()) group(part.title) {
                of.groupBy { it.name }.forEach { (name, same) -> same.forEachIndexed { n, t ->
                    num("heat.${part.name}.$name.$n", name, t.celsius, report.limits[name]?.let { s(R.string.h_limit_note, Units.temp(it)) },
                        if (t.status >= 3) Level.BAD else if (t.status > 0) Level.WARN else Level.NONE) { Units.temp(it) }
                } }
            }
        }
        group(R.string.g_cooling) {
            report.cooling.forEachIndexed { n, (name, step) -> num("cool.$n.$name", name, step.toFloat(), s(R.string.h_cooling_note), if (step > 0) Level.WARN else Level.NONE) { if (it <= 0) s(R.string.h_cooling_off) else s(R.string.h_cooling_step, Units.f(it)) } }
        }
        if (temps.isEmpty() && unlocked && lines.isNotEmpty()) group(R.string.g_more_temps) { row("heat.none", R.string.h_none) { s(R.string.h_none_value) } }
    }

    fun statusName(s: Int) = s(when (s) {
        0 -> R.string.h_s0; 1 -> R.string.h_s1; 2 -> R.string.h_s2; 3 -> R.string.h_s3; 4 -> R.string.h_s4; 5 -> R.string.h_s5; 6 -> R.string.h_s6; else -> R.string.unknown
    })

    /** The kernel's own sensors. Many phones hide them from apps, some do not. */
    private fun zoneTemps(): List<Temp> {
        val known = zones ?: (0..130).mapNotNull { n ->
            val dir = "/sys/class/thermal/thermal_zone$n"
            val name = read("$dir/type") ?: return@mapNotNull null
            if (celsius(read("$dir/temp")) == null) null else "$dir/temp" to name
        }.also { zones = it }
        return known.mapNotNull { (path, name) -> celsius(read(path))?.let { Temp(name, partOf(name), it) } }
    }

    override fun brief() = hottest?.let { Units.temp(it.celsius) } ?: Units.temp(battery)

    override fun vitals(v: Vitals) {
        v.thermalStatus = status
        v.headroom = headroom
        hottest?.let { v.hottest = it.celsius; v.hottestName = it.name }
    }

    companion object {
        /** Phones answer in thousandths, tenths or whole degrees. Anything a phone could not survive is no temperature. */
        fun celsius(raw: String?): Float? {
            val v = raw?.toFloatOrNull() ?: return null
            val t = if (v >= 1000 || v <= -1000) v / 1000 else if (v > 150) v / 10 else v
            return t.takeIf { it > -30 && it < 130 && it != 0f }
        }

        private val WORDS = listOf(
            Part.SKIN to Regex("skin|quiet|shell|back[-_ ]?(therm|temp)|front[-_ ]?(therm|temp)|virtual|surface|case"),
            Part.BATTERY to Regex("batt|\\bbat\\b|vbat|\\bbms\\b"),
            Part.CHARGER to Regex("charg|chg|usb|wlc|wireless|conn[-_ ]?therm|smb"),
            Part.GPU to Regex("gpu|g3d|kgsl|mali"),
            Part.NPU to Regex("npu|tpu|nsp|\\bapu|aie|cdsp|hexagon|dsp"),
            Part.CPU to Regex("cpu|tsens|big|little|\\bmid\\b|cluster|apc|soc|\\bap\\b|aoss|exynos|mtkts"),
            Part.MODEM to Regex("modem|mdm|\\bmdmss|\\bpa\\d?\\b|pa[-_]?therm|xo[-_]?therm|rf|nr|lte|wifi|wlan|sub6|mmw"),
            Part.DISPLAY to Regex("disp|lcd|oled|panel|backlight"),
            Part.CAMERA to Regex("cam|flash|isp|video"),
        )
        fun partOf(name: String): Part { val n = name.lowercase(); return WORDS.firstOrNull { it.second.containsMatchIn(n) }?.first ?: Part.OTHER }
    }
}

/** What the thermal service writes about itself. */
class ThermalReport(val temps: List<HeatProbe.Temp>, val cooling: List<Pair<String, Int>>, val limits: Map<String, Float>) {
    companion object {
        val EMPTY = ThermalReport(emptyList(), emptyList(), emptyMap())
        private val TEMP = Regex("Temperature\\{mValue=([^,]+), mType=(-?\\d+), mName=(.*), mStatus=(\\d+)\\}")
        private val COOL = Regex("CoolingDevice\\{mValue=(\\d+), mType=-?\\d+, mName=(.*)\\}")
        private val LIMIT = Regex("TemperatureThreshold\\{mType=-?\\d+, mName=(.*), mHotThrottlingThresholds=\\[([^]]*)]")

        fun parse(lines: List<String>): ThermalReport {
            if (lines.isEmpty()) return EMPTY
            val cached = LinkedHashMap<String, HeatProbe.Temp>(); val live = LinkedHashMap<String, HeatProbe.Temp>()
            val cooling = ArrayList<Pair<String, Int>>(); val limits = HashMap<String, Float>()
            var current = false
            for (l in lines) {
                if (l.startsWith("Current temperatures")) current = true
                TEMP.find(l)?.let { m ->
                    val (value, type, name, status) = m.destructured
                    val part = part(type.toInt()) ?: return@let
                    val t = value.toFloatOrNull()?.takeIf { it > -30 && it < 130 && it != 0f } ?: return@let
                    (if (current) live else cached)["$type.$name"] = HeatProbe.Temp(name, part, t, status.toInt())
                }
                COOL.find(l)?.let { cooling += it.groupValues[2] to it.groupValues[1].toInt() }
                LIMIT.find(l)?.let { m ->
                    // Fourth in the list is where Android calls it severe and slows the phone for real
                    val steps = m.groupValues[2].split(",").map { it.trim().toFloatOrNull() ?: Float.NaN }
                    (steps.getOrNull(3)?.takeIf { !it.isNaN() } ?: steps.firstOrNull { !it.isNaN() })?.let { if (it in 1f..150f) limits[m.groupValues[1]] = it }
                }
            }
            return ThermalReport((live.ifEmpty { cached }).values.toList(), cooling, limits)
        }

        /** Android's own type numbers. 6 to 8 are battery limits in volts, amps and percent, not heat. */
        private fun part(type: Int): HeatProbe.Part? = when (type) {
            0, 13 -> HeatProbe.Part.CPU
            1 -> HeatProbe.Part.GPU
            2 -> HeatProbe.Part.BATTERY
            3 -> HeatProbe.Part.SKIN
            4, 19 -> HeatProbe.Part.CHARGER
            5, 12, 14 -> HeatProbe.Part.MODEM
            6, 7, 8 -> null
            9, 10 -> HeatProbe.Part.NPU
            11 -> HeatProbe.Part.DISPLAY
            15, 16 -> HeatProbe.Part.CAMERA
            else -> HeatProbe.Part.OTHER
        }
    }
}
