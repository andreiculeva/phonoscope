package io.github.andreiculeva.phonoscope.core

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.util.DisplayMetrics
import android.view.Display
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.probes.SystemProps

/** What the app is running on, so that it can call it by its name. */
enum class Body(val one: Int, val many: Int) {
    PHONE(R.string.device_phone, R.string.device_phones),
    TABLET(R.string.device_tablet, R.string.device_tablets),
    /** Car stereos, TV boxes, laptops and whatever comes next. */
    DEVICE(R.string.device_other, R.string.device_others);

    companion object {
        @Volatile private var known: Body? = null

        fun of(c: Context): Body = known ?: (safe { look(c) } ?: DEVICE).also { known = it }

        private fun look(c: Context): Body {
            val pm = c.packageManager
            val battery = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) ?: true
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m)
            // The density the screen was made with: large text must not turn a tablet into a phone
            val density = DisplayMetrics.DENSITY_DEVICE_STABLE / 160f
            return judge(
                traits = SystemProps["ro.build.characteristics"],
                special = c.getSystemService(UiModeManager::class.java).currentModeType !in setOf(Configuration.UI_MODE_TYPE_NORMAL, Configuration.UI_MODE_TYPE_UNDEFINED, Configuration.UI_MODE_TYPE_DESK) ||
                    listOf("org.chromium.arc", PackageManager.FEATURE_PC, PackageManager.FEATURE_LEANBACK, PackageManager.FEATURE_AUTOMOTIVE).any { pm.hasSystemFeature(it) },
                battery = battery,
                folds = pm.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE),
                calls = pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY),
                smallestDp = minOf(m.widthPixels, m.heightPixels) / density,
            )
        }

        fun judge(traits: String, special: Boolean, battery: Boolean, folds: Boolean, calls: Boolean, smallestDp: Float): Body = when {
            special || !battery -> DEVICE
            "tablet" in traits -> TABLET
            // A folding phone is as wide as a tablet when open, and still a phone
            folds && calls -> PHONE
            smallestDp >= 600 -> TABLET
            calls -> PHONE
            else -> DEVICE
        }

        private val SLOT = Regex("\\{([dD])(s?)\\}")

        /** Fills in the name wherever a text leaves room for it: {d} phone, {D} Phone, {ds} phones, {Ds} Phones. */
        fun name(text: String, one: String, many: String): String = if ('{' !in text) text else SLOT.replace(text) { m ->
            val word = if (m.groupValues[2].isEmpty()) one else many
            if (m.groupValues[1] == "D") word.replaceFirstChar { it.uppercase() } else word
        }
    }
}

/** A text of the app, speaking of the phone, tablet or device it is on. */
fun Context.text(id: Int, vararg args: Any): String {
    val raw = if (args.isEmpty()) getString(id) else getString(id, *args)
    if ('{' !in raw) return raw
    val body = Body.of(applicationContext ?: this)
    return Body.name(raw, getString(body.one), getString(body.many))
}
