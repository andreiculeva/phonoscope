package io.github.andreiculeva.phonoscope.probes

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

@SuppressLint("MissingPermission") // Only opened up once the permission is there
class LocationProbe(c: Context) : Probe(c), LocationListener {
    private val lm = c.getSystemService(LocationManager::class.java)
    private var fix: Location? = null
    private var sky: GnssStatus? = null
    private val status = object : GnssStatus.Callback() { override fun onSatelliteStatusChanged(s: GnssStatus) { sky = s } }

    override fun open() {
        if (!Ask.LOCATION.granted(c)) return
        val loop = Looper.myLooper()!!
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) safe { if (p in lm.allProviders) lm.requestLocationUpdates(p, 1000, 0f, this, loop) }
        safe { lm.registerGnssStatusCallback(status, Handler(loop)) }
    }
    override fun close() { safe { lm.removeUpdates(this) }; safe { lm.unregisterGnssStatusCallback(status) }; sky = null; fix = null }

    override fun onLocationChanged(l: Location) {
        val old = fix
        // Masts answer first, satellites better
        if (old == null || l.accuracy <= old.accuracy * 1.5f || l.elapsedRealtimeNanos - old.elapsedRealtimeNanos > 10_000_000_000L) fix = l
    }
    override fun onProviderEnabled(p: String) {}
    override fun onProviderDisabled(p: String) {}
    @Deprecated("Called by Android 10 only") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}

    override fun Out.fill() {
        val on = lm.isLocationEnabled
        group(R.string.g_now) {
            row("loc.on", R.string.l_state) { s(if (on) R.string.on else R.string.off) }
            ask(Ask.LOCATION)
            val f = fix
            if (Ask.LOCATION.granted(c) && on && f == null) row("loc.wait", R.string.l_position) { s(R.string.l_searching) }
            if (f != null) {
                row("loc.lat", R.string.l_lat, secret = true) { degrees(f.latitude) }
                row("loc.lon", R.string.l_lon, secret = true) { degrees(f.longitude) }
                num("loc.acc", R.string.l_accuracy, f.accuracy.takeIf { f.hasAccuracy() }, R.string.l_accuracy_note) { "± ${Units.f(it)} m" }
                num("loc.alt", R.string.l_altitude, if (f.hasAltitude()) f.altitude.toFloat() else null, R.string.l_altitude_note) { "${Units.f(it)} m" }
                num("loc.speed", R.string.l_speed, if (f.hasSpeed()) f.speed * 3.6f else null) { "${Units.f(it, 1)} km/h" }
                num("loc.bearing", R.string.l_bearing, if (f.hasBearing()) f.bearing else null) { "${Units.f(it)}°" }
                row("loc.source", R.string.l_source) { if (f.provider == LocationManager.GPS_PROVIDER) s(R.string.l_satellites) else s(R.string.l_masts) }
                row("loc.age", R.string.l_age) { Units.span((SystemClock.elapsedRealtimeNanos() - f.elapsedRealtimeNanos) / 1_000_000) }
            }
        }
        sky?.let { k ->
            val n = k.satelliteCount
            group(R.string.l_satellites) {
                num("sat.used", R.string.l_used, (0 until n).count { k.usedInFix(it) }.toFloat(), R.string.l_used_note) { Units.f(it) }
                num("sat.seen", R.string.l_seen, n.toFloat()) { Units.f(it) }
                num("sat.best", R.string.l_best, (0 until n).maxOfOrNull { k.getCn0DbHz(it) }, R.string.l_best_note) { "${Units.f(it, 1)} dB‑Hz" }
                for ((id, name) in SYSTEMS) {
                    val of = (0 until n).filter { k.getConstellationType(it) == id }
                    if (of.isNotEmpty()) row("sat.$id", name) { s(R.string.l_used_of, of.count { k.usedInFix(it) }, of.size) }
                }
            }
        }
        group(R.string.g_loc_hw) {
            row("loc.gnss", R.string.l_receiver) { lm.gnssHardwareModelName }
            row("loc.year", R.string.l_year) { lm.gnssYearOfHardware.takeIf { it > 2000 }?.toString() }
            row("loc.providers", R.string.l_providers) { lm.allProviders.joinToString() }
        }
    }

    private fun degrees(d: Double) = "%.6f°".format(d).replace('-', '−')

    override fun brief() = s(if (safe { lm.isLocationEnabled } == true) R.string.on else R.string.off)

    private companion object { val SYSTEMS = listOf(1 to "GPS (USA)", 3 to "GLONASS", 6 to "Galileo (EU)", 5 to "BeiDou", 4 to "QZSS", 7 to "NavIC", 2 to "SBAS") }
}
