package io.github.andreiculeva.phonoscope.probes

import android.content.Context
import android.content.res.Configuration
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Choreographer
import android.view.Display
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import kotlin.math.hypot

class DisplayProbe(c: Context) : Probe(c), Choreographer.FrameCallback {
    private val display: Display? = c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
    private var frames = 0
    private var since = 0L
    private var measured = Float.NaN
    private var counting = false

    override fun open() { frames = 0; since = 0; measured = Float.NaN; counting = true; Looper.myLooper()?.let { Choreographer.getInstance().postFrameCallback(this) } }
    override fun close() { counting = false; Choreographer.getInstance().removeFrameCallback(this) }
    override fun doFrame(t: Long) {
        if (!counting) return
        if (since == 0L) since = t else frames++
        if (t - since > 1_000_000_000L) { measured = frames * 1e9f / (t - since); since = t; frames = 0 }
        Choreographer.getInstance().postFrameCallback(this)
    }

    @Suppress("DEPRECATION")
    override fun Out.fill() {
        val d = display ?: return
        val m = DisplayMetrics().also { d.getRealMetrics(it) }
        val mode = d.mode
        val config = c.resources.configuration
        val cr = c.contentResolver
        group(R.string.g_now) {
            num("display.hz", R.string.y_hz, d.refreshRate) { "${Units.f(it)} Hz" }
            num("display.measured", R.string.y_measured, measured, R.string.y_measured_note) { "${Units.f(it)} fps" }
            row("display.brightness", R.string.y_brightness, R.string.y_brightness_note) { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS).let { "$it / 255" } }
            flag("display.auto", R.string.y_auto) { Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) == 1 }
            row("display.timeout", R.string.y_timeout) { Units.span(Settings.System.getInt(cr, Settings.System.SCREEN_OFF_TIMEOUT).toLong()) }
            if (Build.VERSION.SDK_INT >= 34) num("display.hdrratio", R.string.y_hdr_ratio, safe { if (d.isHdrSdrRatioAvailable) d.hdrSdrRatio else null }, R.string.y_hdr_ratio_note) { "${Units.f(it, 2)}×" }
            flag("display.dark", R.string.y_dark) { config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES }
        }
        group(R.string.g_panel) {
            row("display.res", R.string.y_res) { "${mode.physicalWidth} × ${mode.physicalHeight}" }
            row("display.used", R.string.y_used) { Point().also { d.getRealSize(it) }.let { if (minOf(it.x, it.y) != minOf(mode.physicalWidth, mode.physicalHeight)) "${it.x} × ${it.y}" else null } }
            row("display.size", R.string.y_size, R.string.y_size_note, est = true) { "${Units.f(hypot(m.widthPixels / m.xdpi, m.heightPixels / m.ydpi), 1)}\"" }
            row("display.ppi", R.string.y_ppi) { "${Units.f((m.xdpi + m.ydpi) / 2)} ppi" }
            row("display.modes", R.string.y_modes) { d.supportedModes.map { it.refreshRate }.distinctBy { Math.round(it) }.sorted().joinToString { Units.f(it) } + " Hz" }
            row("display.hdr", "HDR") {
                val types = if (Build.VERSION.SDK_INT >= 34) mode.supportedHdrTypes else d.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
                types.map { when (it) { 1 -> "Dolby Vision"; 2 -> "HDR10"; 3 -> "HLG"; 4 -> "HDR10+"; else -> null } }.filterNotNull().joinToString().ifEmpty { yes(false) }
            }
            row("display.nits", R.string.y_nits, R.string.y_nits_note) { d.hdrCapabilities?.desiredMaxLuminance?.takeIf { it > 0 }?.let { "${Units.f(it)} nit" } }
            flag("display.wide", R.string.y_wide) { d.isWideColorGamut }
            row("display.cutout", R.string.y_cutout) { d.cutout?.boundingRects?.size?.let { if (it > 0) yes(true) else null } ?: yes(false) }
            row("display.touch", R.string.y_touch) { with(c.packageManager) { when { hasSystemFeature("android.hardware.touchscreen.multitouch.jazzhand") -> s(R.string.y_touch5); hasSystemFeature("android.hardware.touchscreen.multitouch.distinct") -> "2"; else -> null } } }
        }
        group(R.string.g_scaling) {
            row("display.density", R.string.y_density) { "${m.densityDpi} dpi, ${Units.f(m.density, 2)}×" }
            row("display.dp", R.string.y_dp) { "${config.screenWidthDp} × ${config.screenHeightDp} dp" }
            row("display.font", R.string.y_font) { Units.percent(config.fontScale * 100) }
            row("display.anim", R.string.y_anim) { "${Units.f(Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f), 1)}×" }
            row("display.others", R.string.y_others) { c.getSystemService(DisplayManager::class.java).displays.drop(1).joinToString { it.name }.ifEmpty { null } }
        }
    }

    override fun brief(): String = display?.let { "${it.mode.physicalWidth} × ${it.mode.physicalHeight}, ${Units.f(it.refreshRate)} Hz" }.orEmpty()
}
