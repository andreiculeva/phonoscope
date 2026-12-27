package io.github.andreiculeva.phonoscope.probes

import android.content.Context
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics as K
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Size
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import kotlin.math.hypot
import kotlin.math.roundToInt

class CameraProbe(c: Context) : Probe(c) {
    override val every = 1000L
    private val cm = c.getSystemService(CameraManager::class.java)
    private val busy = HashSet<String>()
    private val lit = HashSet<String>()
    private val ids: List<String> by lazy { safe { cm.cameraIdList.toList() }.orEmpty() }
    private var fixed: List<Group>? = null

    private val use = object : CameraManager.AvailabilityCallback() {
        override fun onCameraAvailable(id: String) { busy -= id }
        override fun onCameraUnavailable(id: String) { busy += id }
    }
    private val torch = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, on: Boolean) { if (on) lit += id else lit -= id }
        override fun onTorchModeUnavailable(id: String) { lit -= id }
    }

    override fun open() { val h = Handler(Looper.myLooper()!!); busy.clear(); lit.clear(); cm.registerAvailabilityCallback(use, h); cm.registerTorchCallback(torch, h) }
    override fun close() { cm.unregisterAvailabilityCallback(use); cm.unregisterTorchCallback(torch) }

    override fun Out.fill() {
        group(R.string.g_now) {
            row("cam.count", R.string.v_count) { ids.size.toString() }
            row("cam.busy", R.string.v_busy, R.string.v_busy_note) { if (busy.isEmpty()) yes(false) else busy.sorted().joinToString { name(it) } }
            row("cam.torch", R.string.v_torch) { s(if (lit.isEmpty()) R.string.off else R.string.on) }
        }
        // Lenses do not change while the app is open
        val lenses = fixed ?: Out(c).also { o -> with(o) { ids.forEach { lens(it) } } }.groups.also { fixed = it }
        groups += lenses
    }

    private fun name(id: String) = s(when (safe { cm.getCameraCharacteristics(id)[K.LENS_FACING] }) { 0 -> R.string.v_front; 1 -> R.string.v_back; else -> R.string.v_external }) + " ($id)"

    private fun Out.lens(id: String) {
        val k = safe { cm.getCameraCharacteristics(id) } ?: return
        val sensor = k[K.SENSOR_INFO_PHYSICAL_SIZE]; val focal = k[K.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]
        val pixels = k[K.SENSOR_INFO_PIXEL_ARRAY_SIZE]
        val map = k[K.SCALER_STREAM_CONFIGURATION_MAP]
        group(name(id)) {
            row("cam$id.mp", R.string.v_resolution, R.string.v_resolution_note) {
                val sizes = map?.getOutputSizes(ImageFormat.JPEG).orEmpty().toList() + map?.getHighResolutionOutputSizes(ImageFormat.JPEG).orEmpty()
                sizes.maxByOrNull { it.width.toLong() * it.height }?.let { "${mp(it)}, ${it.width} × ${it.height}" }
            }
            row("cam$id.full", R.string.v_full) { if (Build.VERSION.SDK_INT >= 31) k[K.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION]?.let { mp(it) } else null }
            row("cam$id.aperture", R.string.v_aperture) { k[K.LENS_INFO_AVAILABLE_APERTURES]?.joinToString { "f/${Units.f(it, 1)}" } }
            row("cam$id.focal", R.string.v_focal) { focal?.joinToString { f -> "${Units.f(f, 2)} mm" + if (sensor != null) " (≈ ${(43.27f / hypot(sensor.width, sensor.height) * f).roundToInt()} mm)" else "" } }
            row("cam$id.sensor", R.string.v_sensor) { sensor?.let { "${Units.f(it.width, 2)} × ${Units.f(it.height, 2)} mm" } }
            row("cam$id.pixel", R.string.v_pixel) { if (sensor != null && pixels != null) "${Units.f(sensor.width / pixels.width * 1000, 2)} µm" else null }
            row("cam$id.iso", "ISO") { k[K.SENSOR_INFO_SENSITIVITY_RANGE]?.let { "${it.lower} – ${it.upper}" } }
            row("cam$id.shutter", R.string.v_shutter) { k[K.SENSOR_INFO_EXPOSURE_TIME_RANGE]?.let { "${exposure(it.lower)} – ${exposure(it.upper)}" } }
            row("cam$id.video", R.string.v_video) {
                val sizes = map?.getOutputSizes(SurfaceTexture::class.java).orEmpty().filter { it.width >= 1280 }
                val best = map?.getOutputSizes(android.media.MediaRecorder::class.java).orEmpty().maxByOrNull { it.width.toLong() * it.height } ?: sizes.firstOrNull()
                val fps = map?.highSpeedVideoFpsRanges?.maxOfOrNull { it.upper }
                best?.let { "${it.width} × ${it.height}" + if (fps != null) ", ${s(R.string.v_slow, fps)}" else "" }
            }
            row("cam$id.zoom", R.string.v_zoom) { (if (Build.VERSION.SDK_INT >= 30) k[K.CONTROL_ZOOM_RATIO_RANGE]?.let { "${Units.f(it.lower, 1)} – ${Units.f(it.upper, 1)}×" } else null) ?: k[K.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM]?.let { "${Units.f(it, 1)}×" } }
            flag("cam$id.ois", R.string.v_ois) { k[K.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION]?.any { it == 1 } }
            flag("cam$id.flash", R.string.v_flash) { k[K.FLASH_INFO_AVAILABLE] }
            flag("cam$id.raw", R.string.v_raw) { k[K.REQUEST_AVAILABLE_CAPABILITIES]?.contains(3) }
            row("cam$id.lenses", R.string.v_lenses) { k.physicalCameraIds.size.takeIf { it > 1 }?.toString() }
            row("cam$id.api", R.string.v_level, R.string.v_level_note) { when (k[K.INFO_SUPPORTED_HARDWARE_LEVEL]) { 2 -> "Legacy"; 0 -> "Limited"; 1 -> "Full"; 3 -> "Level 3"; 4 -> "External"; else -> null } }
        }
    }

    private fun mp(z: Size) = "${Units.f(z.width / 1000f * z.height / 1000f, 1)} MP"
    private fun exposure(ns: Long): String { val s = ns / 1e9f; return if (s >= 1) "${Units.f(s, 1)} s" else if (s > 0) "1/${Units.n((1 / s).toLong())} s" else "0 s" }

    override fun brief() = c.resources.getQuantityString(R.plurals.v_brief, ids.size, ids.size)
}
