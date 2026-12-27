package io.github.andreiculeva.phonoscope.probes

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.*
import android.telephony.euicc.EuiccManager
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import java.util.Locale

@SuppressLint("MissingPermission") // Every read is allowed to fail
class MobileProbe(c: Context) : Probe(c) {
    private val tm = c.getSystemService(TelephonyManager::class.java)
    private var override = 0
    private var listener: Any? = null

    override fun open() {
        if (Build.VERSION.SDK_INT >= 31) {
            val h = Handler(Looper.myLooper()!!)
            val l = object : TelephonyCallback(), TelephonyCallback.DisplayInfoListener {
                override fun onDisplayInfoChanged(i: TelephonyDisplayInfo) { override = i.overrideNetworkType }
            }
            tm.registerTelephonyCallback({ h.post(it) }, l); listener = l
        }
    }

    override fun close() { if (Build.VERSION.SDK_INT >= 31) (listener as? TelephonyCallback)?.let { tm.unregisterTelephonyCallback(it) }; listener = null }

    override fun Out.fill() {
        val pm = c.packageManager
        if (!pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) { group(R.string.sec_mobile) { row("mobile.none", R.string.c_none) { s(R.string.no) } }; return }
        val strength = safe { tm.signalStrength }
        val cells = strength?.cellSignalStrengths.orEmpty()
        group(R.string.g_now) {
            row("mobile.operator", R.string.c_operator) { tm.networkOperatorName }
            row("mobile.type", R.string.c_type) { network() }
            num("mobile.dbm", R.string.c_signal, dbm(cells), R.string.c_signal_note, if ((strength?.level ?: 4) == 0) Level.WARN else Level.NONE) { "${Units.f(it)} dBm" }
            row("mobile.level", R.string.c_level) { strength?.level?.let { s(R.string.c_level_of, it) } }
            row("mobile.data", R.string.c_data) { when (tm.dataState) { 2 -> s(R.string.c_connected); 1 -> s(R.string.c_connecting); 0 -> s(R.string.c_disconnected); 3 -> s(R.string.c_suspended); else -> null } }
            flag("mobile.roaming", R.string.c_roaming) { tm.isNetworkRoaming }
            ask(Ask.PHONE)
        }
        cells.forEachIndexed { k, cell ->
            when (cell) {
                is CellSignalStrengthNr -> group("5G") {
                    num("nr$k.rsrp", "SS‑RSRP", ok(cell.ssRsrp), s(R.string.c_rsrp_note)) { "${Units.f(it)} dBm" }
                    num("nr$k.rsrq", "SS‑RSRQ", ok(cell.ssRsrq), s(R.string.c_rsrq_note)) { "${Units.f(it)} dB" }
                    num("nr$k.sinr", "SS‑SINR", ok(cell.ssSinr), s(R.string.c_sinr_note)) { "${Units.f(it)} dB" }
                }
                is CellSignalStrengthLte -> group("4G LTE") {
                    num("lte$k.rsrp", "RSRP", ok(cell.rsrp), s(R.string.c_rsrp_note)) { "${Units.f(it)} dBm" }
                    num("lte$k.rsrq", "RSRQ", ok(cell.rsrq), s(R.string.c_rsrq_note)) { "${Units.f(it)} dB" }
                    num("lte$k.sinr", "SINR", ok(cell.rssnr), s(R.string.c_sinr_note)) { "${Units.f(it)} dB" }
                    num("lte$k.rssi", "RSSI", ok(cell.rssi)) { "${Units.f(it)} dBm" }
                }
                else -> group(cell.javaClass.simpleName.removePrefix("CellSignalStrength")) { num("cell$k.dbm", R.string.c_signal, ok(cell.dbm)) { "${Units.f(it)} dBm" } }
            }
        }
        group(R.string.g_cell) {
            if (c.has(android.Manifest.permission.ACCESS_FINE_LOCATION)) tm.allCellInfo?.filter { it.isRegistered }?.forEachIndexed { k, i ->
                when (i) {
                    is CellInfoLte -> i.cellIdentity.let { id ->
                        row("cell$k.id", R.string.c_cell_id, secret = true) { "${id.ci}, eNB ${id.ci shr 8}".takeIf { id.ci != Int.MAX_VALUE } }
                        row("cell$k.tac", "TAC", secret = true) { ok(id.tac)?.toInt()?.toString() }
                        row("cell$k.pci", "PCI") { ok(id.pci)?.toInt()?.toString() }
                        row("cell$k.earfcn", "EARFCN") { ok(id.earfcn)?.toInt()?.toString() }
                        if (Build.VERSION.SDK_INT >= 30) row("cell$k.band", R.string.c_band) { id.bands.joinToString { "B$it" } }
                        row("cell$k.width", R.string.c_width) { ok(id.bandwidth)?.let { "${Units.f(it / 1000)} MHz" } }
                    }
                    is CellInfoNr -> (i.cellIdentity as CellIdentityNr).let { id ->
                        row("cell$k.id", R.string.c_cell_id, secret = true) { id.nci.takeIf { it != Long.MAX_VALUE }?.toString() }
                        row("cell$k.tac", "TAC", secret = true) { ok(id.tac)?.toInt()?.toString() }
                        row("cell$k.pci", "PCI") { ok(id.pci)?.toInt()?.toString() }
                        row("cell$k.arfcn", "NR‑ARFCN") { ok(id.nrarfcn)?.toInt()?.toString() }
                        if (Build.VERSION.SDK_INT >= 30) row("cell$k.band", R.string.c_band) { id.bands.joinToString { "n$it" } }
                    }
                    else -> row("cell$k.raw", R.string.c_cell_id, secret = true) { i.toString().substringAfter("CellIdentity").substringAfter("{").substringBefore("}").take(90) }
                }
            } else ask(Ask.LOCATION)
        }
        group("SIM") {
            row("sim.state", R.string.c_sim_state) { s(when (tm.simState) { 5 -> R.string.c_sim_ready; 1 -> R.string.c_sim_absent; 2, 3, 4, 7 -> R.string.c_sim_locked; else -> R.string.unknown }) }
            row("sim.operator", R.string.c_sim_operator) { tm.simOperatorName }
            row("sim.country", R.string.c_country) { tm.simCountryIso?.takeIf { it.isNotEmpty() }?.let { Locale("", it).displayCountry } }
            row("sim.code", "MCC / MNC") { tm.simOperator?.takeIf { it.length > 3 }?.let { "${it.take(3)} / ${it.drop(3)}" } }
            row("sim.slots", R.string.c_slots) { if (Build.VERSION.SDK_INT >= 30) "${tm.supportedModemCount} / ${tm.activeModemCount}" else "${@Suppress("DEPRECATION") tm.phoneCount}" }
            flag("sim.esim", R.string.c_esim) { c.getSystemService(EuiccManager::class.java)?.isEnabled == true }
            row("sim.radio", R.string.c_radio) { Build.getRadioVersion()?.split(",")?.distinct()?.joinToString()?.takeIf { it != "unknown" } }
        }
    }

    private fun ok(v: Int): Float? = v.takeIf { it != Int.MAX_VALUE && it != Int.MIN_VALUE }?.toFloat()
    private fun dbm(cells: List<CellSignalStrength>): Float? = cells.map { it.dbm }.firstOrNull { it in -160..-20 }?.toFloat()

    private fun network(): String? {
        val t = safe { tm.dataNetworkType } ?: return null
        return when {
            override == 3 || override == 4 -> s(R.string.c_5g_nsa)
            override == 5 -> "5G+"
            override == 1 || override == 2 -> "4G+ (LTE‑A)"
            else -> when (t) {
                TelephonyManager.NETWORK_TYPE_NR -> s(R.string.c_5g_sa); TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                TelephonyManager.NETWORK_TYPE_HSPAP -> "3G HSPA+"; TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSDPA, TelephonyManager.NETWORK_TYPE_HSUPA -> "3G HSPA"
                TelephonyManager.NETWORK_TYPE_UMTS -> "3G UMTS"; TelephonyManager.NETWORK_TYPE_EDGE -> "2G EDGE"; TelephonyManager.NETWORK_TYPE_GPRS -> "2G GPRS"; TelephonyManager.NETWORK_TYPE_GSM -> "2G GSM"
                TelephonyManager.NETWORK_TYPE_IWLAN -> s(R.string.c_wifi_calling); else -> null
            }
        }
    }

    override fun brief(): String = when {
        !c.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY) -> s(R.string.c_brief_none)
        else -> listOfNotNull(tm.networkOperatorName?.takeIf { it.isNotBlank() }, network()).joinToString().ifEmpty { s(R.string.c_brief_nosim) }
    }
}
