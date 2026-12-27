package io.github.andreiculeva.phonoscope.probes

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

class BatteryProbe(c: Context) : Probe(c) {
    private val bm = c.getSystemService(BatteryManager::class.java)
    private val pm = c.getSystemService(PowerManager::class.java)
    private val prefs = c.getSharedPreferences("power", 0)
    private val meter = PowerMeter(
        if (prefs.contains("micro")) prefs.getBoolean("micro", true) else null,
        prefs.getInt("dischargeSign", 0), prefs.getBoolean("signed", false))
    private val stats = Dump("batterystats", arrayOf("--charged"), 600_000) { "Max learned battery capacity" in it }
    private val rails = if (Build.VERSION.SDK_INT >= 35) safe { Rails(c) } else null

    /** Set by the emulator test, to see the app on a phone that reports no current. */
    private val blind = prefs.getBoolean("blind", false)

    private var level = Float.NaN
    private var temp = Float.NaN
    private var charging = false
    private var plugged = false
    private var health = Level.NONE
    private var power = PowerMeter.Output(Float.NaN, Float.NaN, PowerMeter.Basis.NONE)
    private val recent = ArrayDeque<Float>()
    private val designMah: Float by lazy { designCapacity() }

    override fun reset() { stats.clear(); super.reset() }

    override fun Out.fill() {
        val now = SystemClock.elapsedRealtime()
        val i: Intent = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plug = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100f / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
        var volts = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) / 1000f
        if (volts > 0 && volts < 0.1f) volts *= 1000 // Some phones answer in volts
        plugged = plug != 0
        charging = plugged && status == BatteryManager.BATTERY_STATUS_CHARGING
        val healthCode = i.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)

        val counter = safe { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).toLong() }?.takeIf { it > 0 }
            // A few phones answer in milliamp-hours
            ?.let { if (it < 20_000) it * 1000 else it }
        val msToFull = safe { bm.computeChargeTimeRemaining() }?.takeIf { it > 0 }
        val msToEmpty = if (!plugged && Build.VERSION.SDK_INT >= 31) safe { pm.batteryDischargePrediction?.toMillis() } else null
        val capacity = if (designMah > 0) designMah else counter?.let { if (level >= 20) it / 10f / level else 0f } ?: 0f

        power = meter.feed(PowerMeter.Input(now, if (blind) null else safe { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) },
            if (blind) null else counter, level, volts, charging, plugged, capacity, msToFull, msToEmpty))
        remember()
        if (!power.milliamps.isNaN()) { recent.addLast(power.milliamps); if (recent.size > 30) recent.removeFirst() } else recent.clear()

        group(R.string.g_now) {
            power(this)
            num("battery.level", R.string.b_level, level, level = if (level <= 15 && !plugged) Level.WARN else Level.NONE) { Units.percent(it) }
            row("battery.status", R.string.b_status) { s(when (if (plugged) status else BatteryManager.BATTERY_STATUS_DISCHARGING) {
                BatteryManager.BATTERY_STATUS_CHARGING -> R.string.b_charging
                BatteryManager.BATTERY_STATUS_DISCHARGING -> R.string.b_discharging
                BatteryManager.BATTERY_STATUS_FULL -> R.string.b_full
                BatteryManager.BATTERY_STATUS_NOT_CHARGING -> R.string.b_not_charging
                else -> R.string.unknown
            }) }
            num("battery.temp", R.string.temperature, temp, R.string.b_temp_note, tempLevel(temp)) { Units.temp(it) }
            val real = power.basis == PowerMeter.Basis.CURRENT
            num("battery.current", R.string.b_current, power.milliamps, if (real) R.string.b_current_note else R.string.b_estimate_note, est = !real) { "${Units.n(it.toLong())} mA" }
            num("battery.voltage", R.string.b_voltage, volts.takeIf { it > 0 }, R.string.b_voltage_note) { "${Units.f(it, 2)} V" }
            // One line for the question everybody has. Always there, so that nothing below it moves.
            val left = if (charging) msToFull else if (plugged) null else msToEmpty?.takeIf { it > 0 } ?: pace(counter)
            add(Item("battery.left", s(if (plugged) R.string.b_to_full else R.string.b_to_empty), left?.let { Units.span(it, true) } ?: "–", note = s(R.string.b_left_note), kind = if (left == null) Kind.PLAIN else Kind.ESTIMATE))
        }
        group(R.string.g_time) {
            row("battery.tofull", R.string.b_android_full, R.string.b_to_full_note, est = true) { msToFull?.takeIf { charging }?.let { Units.span(it) } }
            row("battery.toempty", R.string.b_android_empty, R.string.b_to_empty_note, est = true) { msToEmpty?.takeIf { it > 0 }?.let { Units.span(it) } }
            row("battery.pace", R.string.b_pace, R.string.b_pace_note, est = true) { if (plugged) null else pace(counter)?.let { Units.span(it) } }
            flag("battery.saver", R.string.b_saver) { pm.isPowerSaveMode }
        }
        group(R.string.g_charger) {
            row("battery.plug", R.string.b_plug) { s(when {
                plug == 0 -> R.string.b_unplugged
                plug and BatteryManager.BATTERY_PLUGGED_AC != 0 -> R.string.b_ac
                plug and BatteryManager.BATTERY_PLUGGED_USB != 0 -> R.string.b_usb
                plug and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> R.string.b_wireless
                plug and 8 != 0 -> R.string.b_dock
                else -> R.string.unknown
            }) }
            row("battery.offer", R.string.b_offer, R.string.b_offer_note) {
                val v = i.getIntExtra("max_charging_voltage", 0) / 1e6f; val a = i.getIntExtra("max_charging_current", 0) / 1e6f
                if (!plugged || v < 1 || a <= 0.01f) null else "${Units.f(v, 1)} V × ${Units.f(a, 2)} A = ${Units.watts(v * a)}"
            }
            row("battery.policy", R.string.b_policy) { when (safe { bm.getIntProperty(9) }) {
                1 -> s(R.string.b_policy_normal); 2 -> s(R.string.b_policy_always); 3 -> s(R.string.b_policy_adaptive); 4 -> s(R.string.b_policy_long); else -> null
            } }
        }
        val soh = safe { bm.getIntProperty(10) }?.takeIf { it in 1..100 }
        val fullMah = fullCharge(counter)
        group(R.string.g_health) {
            health = when (healthCode) {
                BatteryManager.BATTERY_HEALTH_GOOD -> Level.GOOD
                BatteryManager.BATTERY_HEALTH_COLD -> Level.WARN
                BatteryManager.BATTERY_HEALTH_UNKNOWN, 0 -> Level.NONE
                else -> Level.BAD
            }
            add(Item("battery.health", s(R.string.b_health), s(when (healthCode) {
                BatteryManager.BATTERY_HEALTH_GOOD -> R.string.b_h_good
                BatteryManager.BATTERY_HEALTH_OVERHEAT -> R.string.b_h_hot
                BatteryManager.BATTERY_HEALTH_DEAD -> R.string.b_h_dead
                BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> R.string.b_h_volts
                BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> R.string.b_h_fail
                BatteryManager.BATTERY_HEALTH_COLD -> R.string.b_h_cold
                else -> R.string.unknown
            }), level = health, note = s(R.string.b_health_note)))
            if (soh != null) num("battery.soh", R.string.b_soh, soh.toFloat(), R.string.b_soh_note, wear(soh.toFloat())) { Units.percent(it) }
            val full = learned() ?: fullMah
            if (soh == null && full != null && designMah > 0) {
                val pct = full / designMah * 100
                if (pct in 35f..125f) num("battery.wear", R.string.b_wear, pct.coerceAtMost(100f), R.string.b_wear_note, wear(pct), est = true) { Units.percent(it) }
            }
            row("battery.cycles", R.string.b_cycles, R.string.b_cycles_note) {
                val n = i.getIntExtra("android.os.extra.CYCLE_COUNT", -1).takeIf { it > 0 }
                    ?: read("/sys/class/power_supply/battery/cycle_count")?.toIntOrNull()?.takeIf { it > 0 }
                n?.let { Units.n(it.toLong()) }
            }
            row("battery.made", R.string.b_made) { date(7) }
            row("battery.firstuse", R.string.b_first_use) { date(8) }
            row("battery.tech", R.string.b_tech) { i.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it != "Unknown" } }
        }
        group(R.string.g_capacity) {
            num("battery.charge", R.string.b_charge, counter?.div(1000f), R.string.b_charge_note) { Units.mah(it) }
            row("battery.design", R.string.b_design, R.string.b_design_note) { designMah.takeIf { it > 0 }?.let { Units.mah(it) } }
            row("battery.learned", R.string.b_learned, R.string.b_learned_note) { learned()?.let { Units.mah(it) } }
            row("battery.fullnow", R.string.b_fullnow, R.string.b_fullnow_note, est = true) { fullMah?.let { Units.mah(it) } }
            val nwh = safe { bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER) } ?: 0
            row("battery.energy", R.string.b_energy, est = nwh <= 0) { if (nwh > 0) "${Units.f(nwh / 1e9f, 1)} Wh" else counter?.let { "${Units.f(it / 1e6f * volts, 1)} Wh" } }
            if (Ask.UNLOCK.granted(c)) stats.refresh(now)
        }
        if (!Ask.UNLOCK.granted(c)) group(R.string.g_more_battery) { add(Item("ask.battery", s(R.string.ask_battery), "", note = s(R.string.ask_battery_why), ask = Ask.UNLOCK)) }
        rails?.let { r ->
            r.poll()
            group(R.string.g_rails) { for ((name, w) in r.watts()) num("rail.$name", name, w, s(R.string.b_rail_note)) { if (it < 1) "${Units.f(it * 1000)} mW" else Units.watts(it) } }
        }
        group(R.string.g_maker) {
            val b: Bundle = i.extras ?: return@group
            for (k in b.keySet().sorted()) if (k !in KNOWN) @Suppress("DEPRECATION") row("raw.$k", k) { b.get(k)?.toString()?.takeIf { it.length < 60 } }
        }
    }

    /** How long the charge lasts if the phone goes on as it did over the last readings. */
    private fun pace(counter: Long?): Long? {
        val avg = recent.average().toFloat()
        return if (counter == null || avg.isNaN() || avg > -20) null else (counter / 1000f / -avg * 3_600_000f).toLong()
    }

    /** The line everybody opens the app for: how fast the battery fills or empties, and how sure that is. */
    private fun power(out: Out) {
        val w = power.watts
        val est = power.source != PowerSource.MEASURED
        val label = when {
            plugged && !w.isNaN() && abs(w) < 0.05f -> R.string.b_speed_idle
            if (w.isNaN()) charging else w > 0 -> R.string.b_speed_in
            else -> R.string.b_speed_out
        }
        val note = when (power.basis) {
            PowerMeter.Basis.CURRENT -> R.string.b_speed_note
            PowerMeter.Basis.COUNTER -> R.string.b_speed_note_counter
            PowerMeter.Basis.LEVEL -> R.string.b_speed_note_level
            PowerMeter.Basis.PREDICTION -> R.string.b_speed_note_prediction
            PowerMeter.Basis.NONE -> R.string.b_speed_note_none
        }
        val value = if (w.isNaN()) s(R.string.b_speed_wait) else Units.watts(w)
        out.add(Item("battery.power", s(label), value, w, { (if (it > 0.004f) "+" else if (it < -0.004f) "−" else "") + Units.watts(it) }, note = s(note), kind = if (est) Kind.ESTIMATE else Kind.MEASURED))
    }

    private fun remember() {
        val m = meter.micro
        if (m == null || (prefs.contains("micro") && prefs.getBoolean("micro", true) == m &&
                prefs.getInt("dischargeSign", 0) == meter.dischargeSign && prefs.getBoolean("signed", false) == meter.signed)) return
        prefs.edit().putBoolean("micro", m).putInt("dischargeSign", meter.dischargeSign).putBoolean("signed", meter.signed).apply()
    }

    private fun wear(p: Float) = if (p < 70) Level.BAD else if (p < 80) Level.WARN else Level.GOOD

    /** What a full charge would hold today, going by the charge in it now. Too coarse near empty. */
    private fun fullCharge(counter: Long?): Float? = if (counter == null || level < 25) null else counter / 10f / level

    private fun learned(): Float? = stats.lines.firstNotNullOfOrNull { l ->
        if ("Last learned battery capacity" in l) Regex("([\\d.]+) mAh").find(l)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 100 } else null
    }

    private fun date(property: Int): String? {
        val secs = safe { bm.getLongProperty(property) } ?: return null
        return if (secs < 1_262_304_000L || secs > 4_102_444_800L) null else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(secs * 1000))
    }

    /** The capacity on the maker's data sheet. No public call returns it. */
    @SuppressLint("PrivateApi")
    private fun designCapacity(): Float {
        val profile = safe {
            val k = Class.forName("com.android.internal.os.PowerProfile")
            (k.getMethod("getBatteryCapacity").invoke(k.getConstructor(Context::class.java).newInstance(c)) as Double).toFloat()
        }
        // 1000 is the placeholder of phones whose maker never filled it in
        if (profile != null && profile > 500 && profile != 1000f) return profile
        return read("/sys/class/power_supply/battery/charge_full_design")?.toFloatOrNull()?.let { if (it > 100_000) it / 1000 else it }?.takeIf { it > 500 } ?: 0f
    }

    override fun brief(): String {
        val p = if (power.watts.isNaN()) "" else ", " + (if (power.source == PowerSource.ESTIMATED) "≈ " else "") + (if (power.watts > 0) "+" else "−") + Units.watts(power.watts)
        return Units.percent(level) + p
    }

    override fun vitals(v: Vitals) {
        v.level = level; v.charging = charging; v.plugged = plugged; v.batteryTemp = temp
        v.batteryHealth = health; v.watts = power.watts; v.power = power.source
    }

    companion object {
        fun tempLevel(t: Float) = when { t.isNaN() -> Level.NONE; t >= 45 -> Level.BAD; t >= 40 || t <= 3 -> Level.WARN; else -> Level.GOOD }

        private val KNOWN = setOf("status", "health", "present", "level", "scale", "icon-small", "plugged", "voltage", "temperature", "technology",
            "max_charging_current", "max_charging_voltage", "charge_counter", "android.os.extra.CYCLE_COUNT", "battery_low", "seq",
            "android.os.extra.CHARGING_STATUS", "android.os.extra.CAPACITY_LEVEL", "invalid_charger")
    }
}
