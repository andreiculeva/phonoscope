package io.github.andreiculeva.phonoscope.probes

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.media.MediaDrm
import android.nfc.NfcAdapter
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.webkit.WebView
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import java.text.DateFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class SystemProbe(c: Context) : Probe(c) {
    private val widevine by lazy { safe { MediaDrm(UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)).let { d -> d.getPropertyString("securityLevel").also { d.close() } } } }
    private val rooted by lazy { listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/vendor/bin/su", "/product/bin/su").any { java.io.File(it).exists() } }

    override fun Out.fill() {
        val pm = c.packageManager; val cr = c.contentResolver
        val up = SystemClock.elapsedRealtime(); val awake = SystemClock.uptimeMillis()
        group(R.string.g_running) {
            row("sys.up", R.string.o_uptime) { Units.span(up) }
            row("sys.booted", R.string.o_booted) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(System.currentTimeMillis() - up)) }
            row("sys.sleep", R.string.o_sleep, R.string.o_sleep_note) { "${Units.span(up - awake)}, ${Units.percent((up - awake) * 100f / up)}" }
            row("sys.boots", R.string.o_boots, R.string.o_boots_note) { Units.n(Settings.Global.getInt(cr, Settings.Global.BOOT_COUNT).toLong()) }
        }
        group(R.string.g_phone) {
            row("sys.name", R.string.o_name, secret = true) { Settings.Global.getString(cr, Settings.Global.DEVICE_NAME) }
            row("sys.maker", R.string.o_maker) { Build.MANUFACTURER.replaceFirstChar { it.uppercase() } }
            row("sys.model", R.string.o_model) { listOf(SystemProps["ro.product.marketname"], SystemProps["ro.config.marketing_name"], SystemProps["ro.vendor.oplus.market.name"]).firstOrNull { it.isNotEmpty() }?.let { "$it (${Build.MODEL})" } ?: Build.MODEL }
            row("sys.code", R.string.o_code) { "${Build.DEVICE}, ${Build.PRODUCT}" }
            row("sys.sku", "SKU") { if (Build.VERSION.SDK_INT >= 31) Build.SKU.takeIf { it != Build.UNKNOWN } else null }
        }
        group("Android") {
            row("sys.version", R.string.o_version) { "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" }
            row("sys.skin", R.string.o_skin) { skin() }
            val patch = safe { LocalDate.parse(Build.VERSION.SECURITY_PATCH) }
            val months = patch?.let { ChronoUnit.MONTHS.between(it, LocalDate.now()).toInt() }
            if (patch != null && months != null) add(Item("sys.patch", s(R.string.o_patch), DateFormat.getDateInstance(DateFormat.MEDIUM).format(java.sql.Date.valueOf(patch.toString())),
                level = if (months >= 12) Level.BAD else if (months >= 6) Level.WARN else Level.GOOD, note = s(R.string.o_patch_note, months.coerceAtLeast(0))))
            row("sys.play", R.string.o_play) { pm.getPackageInfo("com.google.android.modulemetadata", 0).versionName }
            row("sys.gms", R.string.o_gms) { pm.getPackageInfo("com.google.android.gms", 0).versionName }
            row("sys.webview", "WebView") { WebView.getCurrentWebViewPackage()?.versionName }
            row("sys.build", R.string.o_build) { Build.DISPLAY }
            row("sys.fingerprint", R.string.o_fingerprint) { Build.FINGERPRINT }
            row("sys.kernel", R.string.o_kernel) { System.getProperty("os.version") }
            row("sys.bootloader", R.string.o_bootloader) { Build.BOOTLOADER.takeIf { it != Build.UNKNOWN } }
            row("sys.first", R.string.o_first, R.string.o_first_note) { SystemProps["ro.product.first_api_level"].toIntOrNull()?.let { "API $it" } }
        }
        group(R.string.g_security) {
            row("sys.root", R.string.o_root, R.string.o_root_note) { s(if (rooted) R.string.o_root_found else R.string.o_root_none) }
            row("sys.verified", R.string.o_verified, R.string.o_verified_note) { when (SystemProps["ro.boot.verifiedbootstate"]) { "green" -> s(R.string.o_vb_green); "yellow" -> s(R.string.o_vb_yellow); "orange" -> s(R.string.o_vb_orange); "red" -> s(R.string.o_vb_red); else -> null } }
            flag("sys.dev", R.string.o_dev) { Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1 }
            flag("sys.adb", R.string.o_adb) { Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1 }
            row("sys.lock", R.string.o_lock) { yes(c.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure) }
            row("sys.bio", R.string.o_bio) {
                listOfNotNull(if (pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) s(R.string.o_finger) else null, if (pm.hasSystemFeature("android.hardware.biometrics.face")) s(R.string.o_face) else null).joinToString().ifEmpty { yes(false) }
            }
            if (Build.VERSION.SDK_INT >= 30) row("sys.bioclass", R.string.o_bio_class, R.string.o_bio_class_note) {
                val b = c.getSystemService(BiometricManager::class.java)
                when { b.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS -> s(R.string.o_bio_strong); b.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS -> s(R.string.o_bio_weak); else -> s(R.string.o_bio_unset) }
            }
            flag("sys.strongbox", R.string.o_strongbox, R.string.o_strongbox_note) { pm.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE) }
            row("sys.widevine", "Widevine", s(R.string.o_widevine_note)) { widevine }
        }
        group(R.string.g_has) {
            row("sys.nfc", "NFC") { NfcAdapter.getDefaultAdapter(c)?.let { s(if (it.isEnabled) R.string.on else R.string.off) } ?: s(R.string.no) }
            flag("sys.uwb", R.string.o_uwb, R.string.o_uwb_note) { pm.hasSystemFeature("android.hardware.uwb") }
            flag("sys.ir", R.string.o_ir) { pm.hasSystemFeature(PackageManager.FEATURE_CONSUMER_IR) }
            flag("sys.otg", R.string.o_otg) { pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST) }
            flag("sys.satellite", R.string.o_sat) { pm.hasSystemFeature("android.hardware.telephony.satellite") }
        }
        group(R.string.g_software) {
            flag("sys.treble", R.string.o_treble) { SystemProps["ro.treble.enabled"].ifEmpty { null }?.toBoolean() }
            row("sys.ab", R.string.o_ab, R.string.o_ab_note) { SystemProps["ro.build.ab_update"].ifEmpty { null }?.let { yes(it == "true") } }
            row("sys.vm", "ART") { System.getProperty("java.vm.version") }
            row("sys.features", R.string.o_features) { pm.systemAvailableFeatures.count { it.name != null }.toString() }
            row("sys.language", R.string.o_language) { Locale.getDefault().let { "${it.displayName} (${it.toLanguageTag()})" } }
            row("sys.zone", R.string.o_zone) { TimeZone.getDefault().let { "${it.id}, ${it.getDisplayName(it.inDaylightTime(Date()), TimeZone.SHORT)}" } }
            flag("sys.autotime", R.string.o_autotime) { Settings.Global.getInt(cr, Settings.Global.AUTO_TIME, 0) == 1 }
        }
    }

    private fun skin(): String? {
        SystemProps["ro.build.version.oneui"].toIntOrNull()?.let { v -> return "One UI ${v / 10000}.${v / 100 % 100}" + if (v % 100 > 0) ".${v % 100}" else "" }
        SystemProps["ro.mi.os.version.name"].ifEmpty { null }?.let { return "HyperOS " + it.removePrefix("OS") }
        SystemProps["ro.miui.ui.version.name"].ifEmpty { null }?.let { return "MIUI " + it.removePrefix("V") }
        SystemProps["ro.build.version.oplusrom"].ifEmpty { null }?.let { return "ColorOS / OxygenOS $it" }
        SystemProps["ro.vivo.os.build.display.id"].ifEmpty { null }?.let { return it }
        SystemProps["ro.build.version.emui"].ifEmpty { null }?.let { return it.replace('_', ' ') }
        return null
    }

    override fun brief() = "Android ${Build.VERSION.RELEASE}"
}
