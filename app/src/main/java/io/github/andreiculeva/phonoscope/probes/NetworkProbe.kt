package io.github.andreiculeva.phonoscope.probes

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.telephony.TelephonyManager
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

class NetworkProbe(c: Context) : Probe(c) {
    private val cm = c.getSystemService(ConnectivityManager::class.java)
    private val wm = c.applicationContext.getSystemService(WifiManager::class.java)
    private val tm = c.getSystemService(TelephonyManager::class.java)
    private var rx = -1L
    private var tx = -1L
    private var at = 0L
    private var down = Float.NaN
    private var up = Float.NaN
    private var wifi: WifiInfo? = null
    private var caps: NetworkCapabilities? = null
    private var name = ""

    override fun open() { rx = -1 }

    override fun Out.fill() {
        val now = SystemClock.elapsedRealtime()
        val r = TrafficStats.getTotalRxBytes(); val t = TrafficStats.getTotalTxBytes()
        if (rx >= 0 && now > at && r >= rx && t >= tx) { down = (r - rx) * 1000f / (now - at); up = (t - tx) * 1000f / (now - at) }
        rx = r; tx = t; at = now

        val net = cm.activeNetwork
        caps = net?.let { safe { cm.getNetworkCapabilities(it) } }
        val link: LinkProperties? = net?.let { safe { cm.getLinkProperties(it) } }
        val n = caps
        val onWifi = n?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        @Suppress("DEPRECATION")
        wifi = safe { wm.connectionInfo }?.takeIf { it.networkId != -1 || it.rssi > -127 }
        name = when {
            n == null -> s(R.string.n_none)
            n.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && onWifi -> "VPN, Wi‑Fi"
            onWifi -> "Wi‑Fi"
            n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> s(R.string.n_mobile)
            n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            n.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
            n.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> s(R.string.unknown)
        }

        group(R.string.g_now) {
            row("net.type", R.string.n_type) { name }
            num("net.down", R.string.n_down, down, R.string.n_down_note) { Units.rate(it) }
            num("net.up", R.string.n_up, up, R.string.n_down_note) { Units.rate(it) }
            flag("net.valid", R.string.n_valid, R.string.n_valid_note) { n?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) }
            flag("net.metered", R.string.n_metered) { if (n == null) null else cm.isActiveNetworkMetered }
            flag("net.vpn", R.string.n_vpn) { n?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
            row("net.estdown", R.string.n_est_down, R.string.n_est_note, est = true) { n?.linkDownstreamBandwidthKbps?.takeIf { it > 0 }?.let { mbit(it / 1000f) } }
            row("net.estup", R.string.n_est_up, R.string.n_est_note, est = true) { n?.linkUpstreamBandwidthKbps?.takeIf { it > 0 }?.let { mbit(it / 1000f) } }
        }
        group("Wi‑Fi") {
            val w = wifi
            flag("wifi.on", R.string.w_on) { wm.isWifiEnabled }
            if (w != null && onWifi) {
                row("wifi.ssid", R.string.w_name, secret = true) { @Suppress("DEPRECATION") w.ssid?.trim('"')?.takeIf { it != WifiManager.UNKNOWN_SSID && it.isNotEmpty() } }
                num("wifi.rssi", R.string.w_signal, w.rssi.toFloat().takeIf { it > -127 && it < 0 }, R.string.w_signal_note, if (w.rssi < -80) Level.WARN else Level.NONE) { "${Units.f(it)} dBm" }
                num("wifi.rxlink", R.string.w_link_down, w.rxLinkSpeedMbps.takeIf { it > 0 }?.toFloat(), R.string.w_link_note) { mbit(it) }
                num("wifi.txlink", R.string.w_link_up, w.txLinkSpeedMbps.takeIf { it > 0 }?.toFloat(), R.string.w_link_note) { mbit(it) }
                if (Build.VERSION.SDK_INT >= 30) {
                    row("wifi.standard", R.string.w_standard) { standard(w.wifiStandard) }
                    row("wifi.max", R.string.w_max) { w.maxSupportedRxLinkSpeedMbps.takeIf { it > 0 }?.let { mbit(it.toFloat()) } }
                }
                row("wifi.freq", R.string.w_channel) { channel(w.frequency) }
                row("wifi.security", R.string.w_security) { if (Build.VERSION.SDK_INT >= 31) security(w.currentSecurityType) else null }
                row("wifi.bssid", R.string.w_bssid, secret = true) { w.bssid?.takeIf { it != "02:00:00:00:00:00" } }
                ask(Ask.LOCATION)
            }
        }
        group(R.string.g_address) {
            row("net.iface", R.string.n_iface) { link?.interfaceName }
            link?.linkAddresses?.forEachIndexed { k, a -> row("net.ip$k", if (a.address.address.size == 4) "IPv4" else "IPv6", secret = true) { "${a.address.hostAddress?.substringBefore('%')}/${a.prefixLength}" } }
            row("net.gateway", R.string.n_gateway, secret = true) { link?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress?.substringBefore('%') }
            row("net.dns", "DNS", secret = true) { link?.dnsServers?.joinToString("\n") { it.hostAddress?.substringBefore('%').orEmpty() } }
            row("net.privatedns", R.string.n_private_dns) { link?.let { l -> l.privateDnsServerName ?: yes(l.isPrivateDnsActive) } }
            row("net.mtu", "MTU") { link?.mtu?.takeIf { it > 0 }?.toString() }
            row("net.domains", R.string.n_domains) { link?.domains }
        }
        group(R.string.g_traffic) {
            val mrx = TrafficStats.getMobileRxBytes(); val mtx = TrafficStats.getMobileTxBytes()
            row("net.totaldown", R.string.n_total_down) { Units.disk(r) }
            row("net.totalup", R.string.n_total_up) { Units.disk(t) }
            row("net.mobiledown", R.string.n_mobile_down) { Units.disk(mrx) }
            row("net.mobileup", R.string.n_mobile_up) { Units.disk(mtx) }
        }
        group(R.string.g_wifi_can) {
            row("wifi.bands", R.string.w_bands) {
                listOfNotNull(if (Build.VERSION.SDK_INT < 31 || wm.is24GHzBandSupported) "2.4" else null, if (wm.is5GHzBandSupported) "5" else null,
                    if (Build.VERSION.SDK_INT >= 30 && wm.is6GHzBandSupported) "6" else null, if (Build.VERSION.SDK_INT >= 31 && wm.is60GHzBandSupported) "60" else null).joinToString { it } + " GHz"
            }
            if (Build.VERSION.SDK_INT >= 30) row("wifi.standards", R.string.w_standards) {
                listOf(ScanResult.WIFI_STANDARD_11N, ScanResult.WIFI_STANDARD_11AC, ScanResult.WIFI_STANDARD_11AX, 7, 8).filter { wm.isWifiStandardSupported(it) }.mapNotNull { standard(it) }.joinToString()
            }
            row("wifi.wpa3", R.string.w_wpa3) { yes(wm.isWpa3SaeSupported) }
            row("wifi.direct", "Wi‑Fi Direct") { yes(wm.isP2pSupported) }
            if (Build.VERSION.SDK_INT >= 30) flag("wifi.staap", R.string.w_sta_ap) { wm.isStaApConcurrencySupported }
            row("wifi.rtt", R.string.w_rtt) { yes(c.packageManager.hasSystemFeature("android.hardware.wifi.rtt")) }
        }
    }

    private fun mbit(v: Float) = "${Units.f(v, if (v < 10) 1 else 0)} Mbit/s"

    private fun standard(v: Int) = when (v) { 4 -> "Wi‑Fi 4 (n)"; 5 -> "Wi‑Fi 5 (ac)"; 6 -> "Wi‑Fi 6 (ax)"; 7 -> "WiGig (ad)"; 8 -> "Wi‑Fi 7 (be)"; 1 -> "a/b/g"; else -> null }

    private fun security(v: Int) = when (v) { 0 -> s(R.string.w_open); 1 -> "WEP"; 2 -> "WPA2"; 3 -> "WPA2 Enterprise"; 4 -> "WPA3"; 5, 9 -> "WPA3 Enterprise"; 6 -> "OWE"; 7, 8 -> "WAPI"; 11, 12 -> "Passpoint"; 13 -> "DPP"; else -> null }

    private fun channel(mhz: Int): String? {
        val ch = when (mhz) { 2484 -> 14; in 2412..2472 -> (mhz - 2407) / 5; in 5955..7115 -> (mhz - 5950) / 5; in 5160..5895 -> (mhz - 5000) / 5; else -> return if (mhz > 0) "$mhz MHz" else null }
        return s(R.string.w_channel_value, ch, "$mhz MHz")
    }

    override fun brief() = name

    override fun vitals(v: Vitals) {
        v.down = down; v.up = up
        v.online = caps != null
        v.onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        v.networkName = name
        val w = wifi
        if (v.onWifi && w != null) {
            v.signalDbm = w.rssi
            @Suppress("DEPRECATION")
            v.signalLevel = WifiManager.calculateSignalLevel(w.rssi, 5)
        } else safe { tm.signalStrength }?.let { st ->
            v.signalLevel = st.level
            v.signalDbm = st.cellSignalStrengths.map { it.dbm }.firstOrNull { it in -160..-20 } ?: 0
        }
    }
}
