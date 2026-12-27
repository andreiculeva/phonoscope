package io.github.andreiculeva.phonoscope.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.andreiculeva.phonoscope.R

/** How worried to be about a value. */
enum class Level { NONE, GOOD, WARN, BAD }

/** Something the user can allow, to see values that Android keeps back until then. */
enum class Ask(val title: Int, val why: Int) {
    LOCATION(R.string.ask_location, R.string.ask_location_why),
    PHONE(R.string.ask_phone, R.string.ask_phone_why),
    BLUETOOTH(R.string.ask_bluetooth, R.string.ask_bluetooth_why),
    BODY(R.string.ask_body, R.string.ask_body_why),
    UNLOCK(R.string.ask_unlock, R.string.ask_unlock_why);

    /** Empty when this version of Android needs no permission for it. */
    fun permissions(): Array<String> = when (this) {
        LOCATION -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        PHONE -> if (Build.VERSION.SDK_INT < 33) arrayOf(Manifest.permission.READ_PHONE_STATE) else emptyArray()
        BLUETOOTH -> if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT) else emptyArray()
        BODY -> arrayOf(Manifest.permission.ACTIVITY_RECOGNITION)
        UNLOCK -> UNLOCK_PERMISSIONS
    }

    fun granted(c: Context) = when (this) {
        LOCATION -> c.has(Manifest.permission.ACCESS_FINE_LOCATION)
        else -> permissions().all { c.has(it) }
    }

    companion object {
        val UNLOCK_PERMISSIONS = arrayOf(
            Manifest.permission.DUMP,
            Manifest.permission.BATTERY_STATS,
            Manifest.permission.PACKAGE_USAGE_STATS,
        )
    }
}

fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** Where a value comes from. An estimate must never pass for something the phone measured. */
enum class Kind { PLAIN, MEASURED, ESTIMATE }

/**
 * One reading. [num] is set for values worth plotting, and [fmt] writes them on the graph.
 * [bar], from 0 to 1, draws how full something is, and [axes] holds values that belong side by side.
 * [secret] values identify the phone or where it is, and are left out of shared reports.
 */
class Item(
    val id: String,
    val label: String,
    val value: String,
    val num: Float = Float.NaN,
    val fmt: ((Float) -> String)? = null,
    val level: Level = Level.NONE,
    val note: String? = null,
    val secret: Boolean = false,
    val ask: Ask? = null,
    val kind: Kind = Kind.PLAIN,
    val bar: Float = Float.NaN,
    val axes: List<Pair<String, String>>? = null,
    val unit: String = "",
) {
    /** The value the way it is shown, so that an estimate looks like one even in plain text. */
    val shown get() = if (kind == Kind.ESTIMATE && value.any { it.isDigit() }) "≈ $value" else value
}

class Group(val title: String, val items: List<Item>)

enum class Section(val title: Int, val icon: Int, vararg val keys: String) {
    BATTERY(R.string.sec_battery, R.drawable.ic_battery, "battery.power", "battery.temp", "battery.level", "battery.left"),
    HEAT(R.string.sec_heat, R.drawable.ic_heat, "heat.battery", "heat.hottest", "heat.headroom", "heat.status"),
    PROCESSOR(R.string.sec_processor, R.drawable.ic_processor, "cpu.average", "cpu.room", "gpu.room", "gpu.freq"),
    MEMORY(R.string.sec_memory, R.drawable.ic_memory, "memory.used", "memory.available"),
    STORAGE(R.string.sec_storage, R.drawable.ic_storage, "disk.used", "disk.free"),
    NETWORK(R.string.sec_network, R.drawable.ic_network, "net.down", "net.up"),
    MOBILE(R.string.sec_mobile, R.drawable.ic_mobile, "mobile.dbm", "mobile.level"),
    SENSORS(R.string.sec_sensors, R.drawable.ic_sensors),
    DISPLAY(R.string.sec_display, R.drawable.ic_display, "display.hz", "display.measured"),
    CAMERA(R.string.sec_camera, R.drawable.ic_camera),
    SOUND(R.string.sec_sound, R.drawable.ic_sound),
    BLUETOOTH(R.string.sec_bluetooth, R.drawable.ic_bluetooth),
    LOCATION(R.string.sec_location, R.drawable.ic_location, "loc.acc", "sat.used"),
    SYSTEM(R.string.sec_system, R.drawable.ic_system);
}

/** What the power figure rests on. */
enum class PowerSource { NONE, MEASURED, ESTIMATED }

/** The handful of values the home screen, the diagnosis and the notification are made of. */
class Vitals {
    var level = Float.NaN
    var charging = false
    var plugged = false
    var batteryTemp = Float.NaN
    var batteryHealth = Level.NONE
    /** Watts into the battery when positive, out of it when negative. */
    var watts = Float.NaN
    var power = PowerSource.NONE
    var coreFreq = FloatArray(0)
    var coreMax = FloatArray(0)
    var cpuGhz = Float.NaN
    var memUsed = 0L
    var memTotal = 0L
    var memLow = false
    var diskUsed = 0L
    var diskTotal = 0L
    var down = Float.NaN
    var up = Float.NaN
    var onWifi = false
    var online = false
    var signalDbm = 0
    var signalLevel = -1
    var networkName = ""
    var thermalStatus = -1
    var hottest = Float.NaN
    var hottestName = ""
    /** 1 is where the phone slows down. */
    var headroom = Float.NaN
}
