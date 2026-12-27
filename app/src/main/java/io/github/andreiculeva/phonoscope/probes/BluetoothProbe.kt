package io.github.andreiculeva.phonoscope.probes

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

@SuppressLint("MissingPermission") // Every read is allowed to fail
class BluetoothProbe(c: Context) : Probe(c) {
    override val every = 2000L
    private val adapter: BluetoothAdapter? = c.getSystemService(BluetoothManager::class.java)?.adapter

    override fun Out.fill() {
        val a = adapter
        if (a == null) { group(R.string.sec_bluetooth) { flag("bt.none", R.string.t_none) { false } }; return }
        val on = a.isEnabled
        val allowed = Ask.BLUETOOTH.granted(c)
        val paired = if (on && allowed) safe { a.bondedDevices }.orEmpty() else emptySet()
        group(R.string.g_now) {
            row("bt.on", R.string.t_state) { s(if (on) R.string.on else R.string.off) }
            row("bt.connected", R.string.t_connected) { if (allowed) paired.count { connected(it) }.toString() else null }
            row("bt.name", R.string.t_name, secret = true) { if (allowed) a.name else null }
            ask(Ask.BLUETOOTH)
        }
        group(R.string.g_paired) {
            for (d in paired.sortedByDescending { connected(it) }) row("bt.${d.address}", safe { if (Build.VERSION.SDK_INT >= 30) d.alias else null } ?: d.name ?: d.address, secret = true) {
                val battery = battery(d)
                if (!connected(d)) s(R.string.t_not_connected) else if (battery != null) s(R.string.t_connected_battery, Units.percent(battery.toFloat())) else s(R.string.t_is_connected)
            }
        }
        if (on) group(R.string.g_can) {
            flag("bt.2m", R.string.t_2m, R.string.t_2m_note) { a.isLe2MPhySupported }
            flag("bt.coded", R.string.t_coded, R.string.t_coded_note) { a.isLeCodedPhySupported }
            flag("bt.adv", R.string.t_adv) { a.isLeExtendedAdvertisingSupported }
            flag("bt.multi", R.string.t_multi) { a.isMultipleAdvertisementSupported }
            if (Build.VERSION.SDK_INT >= 33) { flag("bt.audio", R.string.t_le_audio) { a.isLeAudioSupported == 10 }; flag("bt.broadcast", R.string.t_broadcast) { a.isLeAudioBroadcastSourceSupported == 10 } }
        }
    }

    // Both answers exist in every phone since Android 8, but not in the public documentation
    private fun connected(d: BluetoothDevice) = safe { BluetoothDevice::class.java.getMethod("isConnected").invoke(d) as Boolean } ?: false
    private fun battery(d: BluetoothDevice) = safe { BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(d) as Int }?.takeIf { it in 0..100 }

    override fun brief() = when { adapter == null -> s(R.string.no); safe { adapter.isEnabled } == true -> s(R.string.on); else -> s(R.string.off) }
}
