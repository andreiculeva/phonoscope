package io.github.andreiculeva.phonoscope.core

import android.content.Context
import io.github.andreiculeva.phonoscope.R

/** Puts the readings into one sentence, and lists what deserves a look. */
class Diagnosis(val headline: String, val findings: List<Finding>) {
    class Finding(val level: Level, val text: String, val section: Section)

    companion object {
        fun of(c: Context, v: Vitals, patchMonths: Int): Diagnosis {
            val f = ArrayList<Finding>()
            fun add(l: Level, s: Section, id: Int, vararg a: Any) { f += Finding(l, c.getString(id, *a), s) }
            if (v.batteryTemp >= 45) add(Level.BAD, Section.HEAT, R.string.f_hot, Units.temp(v.batteryTemp))
            else if (v.batteryTemp >= 40) add(Level.WARN, Section.HEAT, R.string.f_warm, Units.temp(v.batteryTemp))
            else if (v.batteryTemp <= 3) add(Level.WARN, Section.HEAT, R.string.f_cold, Units.temp(v.batteryTemp))
            if (v.thermalStatus >= 3) add(Level.BAD, Section.HEAT, R.string.f_throttle) else if (v.thermalStatus > 0) add(Level.WARN, Section.HEAT, R.string.f_throttle_light)
            if (v.batteryHealth == Level.BAD) add(Level.BAD, Section.BATTERY, R.string.f_health)
            if (v.level <= 15 && !v.plugged) add(Level.WARN, Section.BATTERY, R.string.f_level, Units.percent(v.level))
            if (v.memLow) add(Level.WARN, Section.MEMORY, R.string.f_memory)
            if (v.diskTotal > 0) { val free = v.diskTotal - v.diskUsed; if (free < v.diskTotal / 20) add(Level.BAD, Section.STORAGE, R.string.f_disk, Units.disk(free)) else if (free < v.diskTotal / 10) add(Level.WARN, Section.STORAGE, R.string.f_disk, Units.disk(free)) }
            if (patchMonths >= 12) add(Level.WARN, Section.SYSTEM, R.string.f_patch, patchMonths)
            f.sortByDescending { it.level }
            val headline = when {
                v.batteryTemp.isNaN() -> c.getString(R.string.f_reading)
                f.isEmpty() -> c.getString(if (v.charging) R.string.f_good_charging else R.string.f_good)
                else -> c.resources.getQuantityString(R.plurals.f_count, f.size, f.size)
            }
            return Diagnosis(headline, f)
        }
    }
}
