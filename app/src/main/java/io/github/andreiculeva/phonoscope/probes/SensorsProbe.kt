package io.github.andreiculeva.phonoscope.probes

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import kotlin.math.pow
import kotlin.math.sqrt

class SensorsProbe(c: Context) : Probe(c), SensorEventListener {
    override val fast = true
    private val sm = c.getSystemService(SensorManager::class.java)
    private val all: List<Sensor> = safe { sm.getSensorList(Sensor.TYPE_ALL) }.orEmpty().distinctBy { it.name to it.type }
    private val values = HashMap<Sensor, FloatArray>()

    override fun open() {
        val h = Handler(Looper.myLooper()!!)
        // One-shot sensors wait for one event and switch off, there is no value to show
        for (x in all) if (x.reportingMode != Sensor.REPORTING_MODE_ONE_SHOT) safe { sm.registerListener(this, x, SensorManager.SENSOR_DELAY_UI, h) }
    }
    override fun close() { sm.unregisterListener(this); values.clear() }
    override fun onSensorChanged(e: SensorEvent) { values[e.sensor] = e.values.copyOf() }
    override fun onAccuracyChanged(x: Sensor, accuracy: Int) {}

    override fun Out.fill() {
        fun part(title: Int, types: Set<Int>?) = group(title) {
            for (x in all) if (if (types == null) x.type !in GROUPED else x.type in types) sensor(this, x)
            if (title == R.string.g_health_sensors) ask(Ask.BODY)
        }
        part(R.string.g_motion, MOTION); part(R.string.g_position, POSITION); part(R.string.g_around, AROUND)
        part(R.string.g_health_sensors, BODY); part(R.string.g_technical, TECHNICAL); part(R.string.g_other_sensors, null)
    }

    private fun sensor(out: Out, x: Sensor) {
        val id = "sensor.${x.type}.${x.name}"
        val known = NAMES[x.type]
        val label = known?.let { s(it) } ?: x.stringType?.substringAfterLast(".")?.replace('_', ' ')?.takeIf { it.isNotBlank() } ?: x.name
        val note = s(R.string.s_note, x.name, x.vendor, Units.f(x.power, 2), trim(x.maximumRange), trim(x.resolution),
            if (x.minDelay > 0) "${Units.f(1e6f / x.minDelay)} Hz" else s(R.string.s_on_change))
        // Phones often carry the same kind twice: one that wakes them, or one from another maker
        val alike = all.filter { it.type == x.type && it.isWakeUpSensor == x.isWakeUpSensor }
        val named = if (alike.size > 1 && alike.indexOf(x) > 0) "$label ${alike.indexOf(x) + 1}" else label
        val title = if (x.isWakeUpSensor && all.any { it.type == x.type && !it.isWakeUpSensor }) s(R.string.s_wakeup, named) else named
        // Some sensors answer with an absurd number until they have a real one
        val v = values[x]?.takeIf { a -> a.isNotEmpty() && kotlin.math.abs(a[0]) < 1e7f }
        val unit = UNITS[x.type].orEmpty()
        if (v == null) {
            // Until the first value arrives, a dash holds each place that will be filled
            val axes = when (x.type) { 3 -> listOf(s(R.string.s_compass), s(R.string.s_pitch), s(R.string.s_roll)); 14, 16, 35 -> SIX; in THREE -> SIX.take(3); else -> null }
            if (x.reportingMode == Sensor.REPORTING_MODE_ONE_SHOT) out.row(id, title, note) { s(R.string.s_event) }
            else out.add(Item(id, title, NOTHING, note = note, axes = axes?.map { it to NOTHING }, unit = unit))
            return
        }
        fun u(f: Float) = if (unit.isEmpty()) trim(f) else "${trim(f)} $unit"
        fun side(names: String, n: Int, digits: Int = 2) = names.split(" ").take(n).mapIndexed { i, k -> k to Units.f(v[i], digits) }
        fun many(axes: List<Pair<String, String>>, size: Float = Float.NaN) = out.add(Item(id, title, axes.joinToString("  ") { "${it.first} ${it.second}" } + " $unit", size, if (size.isNaN()) null else ::u, note = note, axes = axes, unit = unit))
        when (x.type) {
            // The columns show which way, the graph behind them how strong
            1, 2, 4, 9, 10 -> many(side("X Y Z", 3), sqrt(v[0].pow(2) + v[1].pow(2) + v[2].pow(2)))
            14, 16, 35 -> many(if (v.size >= 6) side("X Y Z", 3) + SIX.drop(3).mapIndexed { i, k -> k to Units.f(v[i + 3], 2) } else side("X Y Z", 3))
            11, 15, 20 -> many(side("X Y Z", 3))
            3 -> many(listOf(s(R.string.s_compass), s(R.string.s_pitch), s(R.string.s_roll)).mapIndexed { i, k -> k to Units.f(v[i]) + "°" })
            Sensor.TYPE_PRESSURE -> {
                out.num(id, title, v[0], note) { u(it) }
                out.num("$id.altitude", s(R.string.s_altitude), SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, v[0]), s(R.string.s_altitude_note), est = true) { "${Units.f(it)} m" }
            }
            Sensor.TYPE_AMBIENT_TEMPERATURE, Sensor.TYPE_TEMPERATURE -> out.num(id, title, v[0], note) { Units.temp(it) }
            Sensor.TYPE_PROXIMITY -> out.row(id, title, note) { s(if (v[0] < x.maximumRange) R.string.s_near else R.string.s_far) + if (x.maximumRange > 5.1f) ", ${u(v[0])}" else "" }
            else -> if (v.size == 1 || x.type in SINGLE) out.num(id, title, v[0], note) { u(it) }
                else many(v.take(6).mapIndexed { i, f -> "${i + 1}" to Units.f(f, 2) })
        }
    }

    private fun trim(f: Float): String = when { f.isNaN() -> "?"; f == 0f -> "0"; kotlin.math.abs(f) >= 100 -> Units.f(f); kotlin.math.abs(f) >= 1 -> Units.f(f, 2); kotlin.math.abs(f) >= 0.001 -> Units.f(f, 4); else -> "%.1e".format(f) }

    override fun brief() = s(R.string.s_brief, all.size)

    private companion object {
        val MOTION = setOf(1, 10, 9, 4, 17, 29, 30)
        val POSITION = setOf(3, 42, 2, 8, 36)
        val AROUND = setOf(5, 6, 7, 12, 13)
        val BODY = setOf(18, 19, 21, 31, 34)
        /** Raw feeds and formulas for programmers, kept apart from what people look for. */
        val TECHNICAL = setOf(11, 15, 20, 14, 16, 35, 28, 37, 38, 39, 40, 41)
        val GROUPED = MOTION + POSITION + AROUND + BODY + TECHNICAL
        const val NOTHING = "–"
        val SIX = listOf("X", "Y", "Z", "ΔX", "ΔY", "ΔZ")
        val THREE = setOf(1, 2, 4, 9, 10, 11, 15, 20)
        val SINGLE = setOf(5, 12, 19, 21, 36, 42)
        val UNITS = mapOf(1 to "m/s²", 9 to "m/s²", 10 to "m/s²", 35 to "m/s²", 4 to "rad/s", 16 to "rad/s", 2 to "µT", 14 to "µT", 5 to "lx", 6 to "hPa", 8 to "cm", 12 to "%", 21 to "bpm", 36 to "°", 42 to "°")
        val NAMES = mapOf(1 to R.string.s1, 2 to R.string.s2, 3 to R.string.s3, 4 to R.string.s4, 5 to R.string.s5, 6 to R.string.s6, 7 to R.string.s13, 8 to R.string.s8, 9 to R.string.s9, 10 to R.string.s10,
            11 to R.string.s11, 12 to R.string.s12, 13 to R.string.s13, 14 to R.string.s14, 15 to R.string.s15, 16 to R.string.s16, 17 to R.string.s17, 18 to R.string.s18, 19 to R.string.s19, 20 to R.string.s20,
            21 to R.string.s21, 28 to R.string.s28, 29 to R.string.s29, 30 to R.string.s30, 31 to R.string.s31, 34 to R.string.s34, 35 to R.string.s35, 36 to R.string.s36, 37 to R.string.s37, 42 to R.string.s42)
    }
}
