package io.github.andreiculeva.phonoscope.probes

import android.annotation.TargetApi
import android.content.Context
import android.os.OutcomeReceiver
import android.os.PowerMonitor
import android.os.PowerMonitorReadings
import android.os.health.SystemHealthManager
import io.github.andreiculeva.phonoscope.core.safe
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

/** Energy meters built into the power supply of some phones, one per part. Android 15 opened them to apps. */
@TargetApi(35)
class Rails(c: Context) {
    private class Reading(val at: Long, val microwattSeconds: Long)

    private val health: SystemHealthManager = c.getSystemService(SystemHealthManager::class.java)
    private val direct = Executor { it.run() }
    private val last = ConcurrentHashMap<String, Reading>()
    private val now = ConcurrentHashMap<String, Float>()
    @Volatile private var monitors: List<PowerMonitor> = emptyList()
    @Volatile private var waiting = false

    init { safe { health.getSupportedPowerMonitors(direct) { monitors = it } } }

    fun poll() {
        val m = monitors
        if (m.isEmpty() || waiting) return
        waiting = true
        safe {
            health.getPowerMonitorReadings(m, direct, object : OutcomeReceiver<PowerMonitorReadings, RuntimeException> {
                override fun onResult(r: PowerMonitorReadings) {
                    for (p in m) {
                        val uws = r.getConsumedEnergy(p); val at = r.getTimestampMillis(p)
                        if (uws == PowerMonitorReadings.ENERGY_UNAVAILABLE.toLong()) continue
                        val old = last[p.name]
                        if (old == null) { last[p.name] = Reading(at, uws); continue }
                        val dt = at - old.at
                        if (dt < 400) continue
                        now[p.name] = (uws - old.microwattSeconds) / 1000f / dt
                        last[p.name] = Reading(at, uws)
                    }
                    waiting = false
                }
                override fun onError(e: RuntimeException) { waiting = false }
            })
        } ?: run { waiting = false }
    }

    /** Hungriest name order would jump about, so they keep the order of the alphabet. */
    fun watts(): List<Pair<String, Float>> = now.entries.filter { it.value >= 0 }.map { nice(it.key) to it.value }.sortedBy { it.first }

    /** "[VSYS_PWR_DISPLAY]:Display" is the meter and the part. People want the part. */
    private fun nice(name: String): String { val short = name.substringAfter("]:").ifEmpty { name }; return if (now.keys.count { it.substringAfter("]:") == short } > 1) name else short }
}
