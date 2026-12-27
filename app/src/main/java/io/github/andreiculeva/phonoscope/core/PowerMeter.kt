package io.github.andreiculeva.phonoscope.core

import kotlin.math.abs

/**
 * Turns what the phone says about its battery into watts.
 *
 * Phones disagree about the unit of the current (microamps by the book, milliamps on many) and
 * about its sign, so both are learned by watching. When there is no usable current at all, the
 * speed is estimated from how the charge moves, and marked as an estimate.
 */
class PowerMeter(var micro: Boolean? = null, var dischargeSign: Int = 0, var signed: Boolean = false) {
    enum class Basis { CURRENT, COUNTER, LEVEL, PREDICTION, NONE }

    class Input(
        val now: Long,
        /** As reported, or null when the phone has no such value. */
        val rawCurrent: Int?,
        val counterUah: Long?,
        /** 0 to 100 */
        val level: Float,
        val volts: Float,
        val charging: Boolean,
        val plugged: Boolean,
        val capacityMah: Float,
        val msToFull: Long?,
        val msToEmpty: Long?,
    )

    class Output(val watts: Float, val milliamps: Float, val basis: Basis) {
        val source get() = when (basis) { Basis.CURRENT -> PowerSource.MEASURED; Basis.NONE -> PowerSource.NONE; else -> PowerSource.ESTIMATED }
    }

    private class Point(val at: Long, val value: Float)
    private val counters = ArrayDeque<Point>()
    private val levels = ArrayDeque<Point>()
    private var wasCharging: Boolean? = null
    private var seenCurrent = false

    fun feed(i: Input): Output {
        if (wasCharging != i.charging) { counters.clear(); levels.clear(); wasCharging = i.charging }
        track(counters, i.now, i.counterUah?.takeIf { it > 0 }?.toFloat())
        track(levels, i.now, i.level.takeIf { !it.isNaN() })

        measured(i)?.let { ma -> return Output(ma * i.volts / 1000, ma, Basis.CURRENT) }

        val volts = if (i.volts > 2) i.volts else NOMINAL_VOLTS
        // Milliamps are milliamp-hours per hour
        rate(counters)?.let { perHour -> return estimate(i, perHour / 1000, volts, Basis.COUNTER) }
        if (i.capacityMah > 0) {
            rate(levels)?.let { perHour -> return estimate(i, perHour / 100 * i.capacityMah, volts, Basis.LEVEL) }
            if (i.charging && (i.msToFull ?: 0) > 60_000 && i.level < 100)
                return estimate(i, (100 - i.level) / 100 * i.capacityMah / (i.msToFull!! / HOUR), volts, Basis.PREDICTION)
            if (!i.plugged && (i.msToEmpty ?: 0) > 60_000 && i.level > 0)
                return estimate(i, -i.level / 100 * i.capacityMah / (i.msToEmpty!! / HOUR), volts, Basis.PREDICTION)
        }
        return Output(Float.NaN, Float.NaN, Basis.NONE)
    }

    private fun estimate(i: Input, ma: Float, volts: Float, basis: Basis): Output {
        // The direction is known for certain, only the speed is a guess
        val m = if (i.charging) abs(ma) else if (!i.plugged) -abs(ma) else ma
        return Output(m * volts / 1000, m, basis)
    }

    /** Milliamps into the battery, or null when the phone does not measure. */
    private fun measured(i: Input): Float? {
        val raw = i.rawCurrent ?: return null
        if (raw == Int.MIN_VALUE || raw == Int.MAX_VALUE) return null
        if (raw == 0) {
            // Zero is right for a full battery on a charger, and impossible for a phone that is on without one
            return if (seenCurrent && i.plugged) 0f else null
        }
        seenCurrent = true
        val size = abs(raw.toLong()).toFloat()
        if (size > MAX_MILLIAMPS) micro = true
        // A nearly full battery takes a trickle, which looks like a flood when misread
        val ma = if (micro ?: (i.plugged && (!i.charging || i.level >= 95))) size / 1000 else size

        val sign = if (raw < 0) -1 else 1
        if (!i.plugged) {
            if (dischargeSign == 0) dischargeSign = sign
            // A few readings can lag behind when the cable is pulled, so one odd sign proves nothing
            else if (sign != dischargeSign) signed = true
            return -ma
        }
        if (dischargeSign != 0 && sign != dischargeSign) signed = true
        // On a phone that never shows a sign, the charging state is all there is to go by
        val draining = if (signed && dischargeSign != 0) sign == dischargeSign else !i.charging
        return if (draining) -ma else ma
    }

    private fun track(q: ArrayDeque<Point>, now: Long, v: Float?) {
        if (v == null) return
        if (q.isEmpty() || q.last().value != v) q.addLast(Point(now, v))
        while (q.size > 2 && now - q.first().at > WINDOW) q.removeFirst()
    }

    /** Change per hour. The first point is skipped: the value may have been there for any length of time. */
    private fun rate(q: ArrayDeque<Point>): Float? {
        if (q.size < 3) return null
        val a = q[1]; val b = q.last()
        val dt = b.at - a.at
        return if (dt < 15_000) null else (b.value - a.value) / (dt / HOUR)
    }

    private companion object {
        const val HOUR = 3_600_000f
        const val WINDOW = 600_000L
        const val NOMINAL_VOLTS = 3.85f
        /** More than any phone battery takes. A larger number has to be microamps. */
        const val MAX_MILLIAMPS = 20_000f
    }
}
