package io.github.andreiculeva.phonoscope.core

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import io.github.andreiculeva.phonoscope.probes.*
import java.util.EnumMap
import java.util.EnumSet
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Samples the phone at a steady pace for as long as somebody is looking, and stops when nobody is:
 * an app that measures heat and power should add as little as it can of either.
 */
@SuppressLint("StaticFieldLeak") // Holds the application, which lives as long as the process
object Engine {
    /** Read at every beat, because the home screen and the diagnosis need them. */
    private val CORE: Set<Section> = EnumSet.of(Section.BATTERY, Section.HEAT, Section.PROCESSOR, Section.MEMORY, Section.STORAGE, Section.NETWORK)

    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("sampler").apply { start() }
    private val h = Handler(thread.looper)
    private var probes: Map<Section, Probe>? = null
    private lateinit var app: Context

    private val owners = HashMap<String, Set<Section>>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val posted = AtomicBoolean()
    private var briefAt = 0L

    @Volatile var interval = 1000L
    @Volatile var data: Map<Section, List<Group>> = emptyMap(); private set
    @Volatile var briefs: Map<Section, String> = emptyMap(); private set
    @Volatile var vitals = Vitals(); private set

    fun init(c: Context) { if (!::app.isInitialized) app = c.applicationContext }

    /** The context the probes read their words from. Changes with the app's language. */
    fun context(c: Context) = h.post { probes?.values?.forEach { it.rest() }; probes = make(c); briefAt = 0 }

    private fun make(c: Context): Map<Section, Probe> = EnumMap<Section, Probe>(Section::class.java).apply {
        put(Section.BATTERY, BatteryProbe(c)); put(Section.HEAT, HeatProbe(c)); put(Section.PROCESSOR, ProcessorProbe(c))
        put(Section.MEMORY, MemoryProbe(c)); put(Section.STORAGE, StorageProbe(c)); put(Section.NETWORK, NetworkProbe(c))
        put(Section.MOBILE, MobileProbe(c)); put(Section.SENSORS, SensorsProbe(c)); put(Section.DISPLAY, DisplayProbe(c))
        put(Section.CAMERA, CameraProbe(c)); put(Section.SOUND, SoundProbe(c)); put(Section.BLUETOOTH, BluetoothProbe(c))
        put(Section.LOCATION, LocationProbe(c)); put(Section.SYSTEM, SystemProbe(c))
    }

    /** Asks for [sections] on top of the essentials. Asking again under the same name replaces the last wish. */
    fun watch(owner: String, sections: Set<Section> = emptySet()) = h.post {
        owners[owner] = sections
        h.removeCallbacks(beat); h.post(beat)
    }

    fun leave(owner: String) = h.post {
        owners.remove(owner)
        if (owners.isEmpty()) { h.removeCallbacks(beat); probes?.values?.forEach { it.rest() } }
    }

    fun permissionsChanged() = h.post { probes?.values?.forEach { it.reset() }; briefAt = 0; h.removeCallbacks(beat); if (owners.isNotEmpty()) h.post(beat) }

    fun listen(l: () -> Unit) { listeners += l }
    fun forget(l: () -> Unit) { listeners -= l }

    private val beat = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val all = probes ?: make(app).also { probes = it }
            val active = EnumSet.copyOf(CORE).apply { owners.values.forEach { addAll(it) } }
            val v = Vitals()
            val next = EnumMap<Section, List<Group>>(Section::class.java).apply { putAll(data) }
            for ((section, probe) in all) {
                if (section !in active) { probe.rest(); continue }
                val groups = probe.sample(now)
                next[section] = groups
                safe { probe.vitals(v) }
                if (probe.fresh) for (g in groups) for (i in g.items) if (!i.num.isNaN()) History.add(i.id, now, i.num)
            }
            val visible = owners.keys.any { it != SERVICE }
            if (visible && (now - briefAt > 5000 || briefs.isEmpty())) {
                briefAt = now
                briefs = all.mapValues { (_, p) -> safe { p.brief() } ?: "" }
            } else if (visible) {
                briefs = briefs.mapValues { (s, old) -> if (s in active) safe { all.getValue(s).brief() } ?: old else old }
            }
            if (v.signalDbm < 0) History.add("signal", now, v.signalDbm.toFloat())
            data = next; vitals = v
            if (posted.compareAndSet(false, true)) main.post { posted.set(false); listeners.forEach { it() } }

            if (owners.isEmpty()) return
            // Nobody reads a notification four times a second
            val pace = if (!visible) maxOf(interval, 5000L) else if (active.any { all.getValue(it).fast }) minOf(interval, 500L) else interval
            h.removeCallbacks(this)
            h.postDelayed(this, maxOf(60L, pace - (SystemClock.elapsedRealtime() - now)))
        }
    }

    const val SERVICE = "service"
}
