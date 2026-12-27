package io.github.andreiculeva.phonoscope.probes

import android.annotation.TargetApi
import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.CpuHeadroomParams
import android.os.GpuHeadroomParams
import android.os.SystemClock
import android.os.health.SystemHealthManager
import android.system.Os
import android.system.OsConstants
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*

class ProcessorProbe(c: Context) : Probe(c) {
    private val cores = Runtime.getRuntime().availableProcessors().let { n -> maxOf(n, (0..31).takeWhile { java.io.File("/sys/devices/system/cpu/cpu$it").exists() }.size) }
    /** In MHz. No core runs below 50, so less than that is a placeholder. */
    private fun freqFile(core: Int, name: String) = read("/sys/devices/system/cpu/cpu$core/cpufreq/$name")?.toFloatOrNull()?.div(1000f)?.takeIf { it >= 50 }
    private val max = FloatArray(cores) { freqFile(it, "cpuinfo_max_freq") ?: 0f }
    private val min = FloatArray(cores) { freqFile(it, "cpuinfo_min_freq") ?: 0f }
    private val now = FloatArray(cores)
    private var average = Float.NaN
    private val designs: List<String?> by lazy { designs() }
    private val gpu: Gpu? by lazy { safe { Gpu.look() } }
    private var cpuRoom = Float.NaN
    private var gpuRoom = Float.NaN
    private var roomAt = 0L
    private var roomless = Build.VERSION.SDK_INT < 36

    override fun Out.fill() {
        val t = SystemClock.elapsedRealtime()
        for (k in 0 until cores) now[k] = freqFile(k, "scaling_cur_freq") ?: freqFile(k, "cpuinfo_cur_freq") ?: 0f
        val running = now.filter { it > 0 }
        average = if (running.isEmpty()) Float.NaN else running.average().toFloat()
        if (!roomless && t - roomAt >= 2000) { roomAt = t; headroom() }

        group(R.string.g_now) {
            num("cpu.average", R.string.p_average, average, R.string.p_average_note) { Units.mhz(it) }
            num("cpu.room", R.string.p_cpu_room, cpuRoom, R.string.p_cpu_room_note, if (cpuRoom < 10) Level.WARN else Level.NONE) { Units.percent(it) }
            num("gpu.room", R.string.p_gpu_room, gpuRoom, R.string.p_gpu_room_note, if (gpuRoom < 10) Level.WARN else Level.NONE) { Units.percent(it) }
            num("gpu.freq", R.string.p_gpu_freq, gpuMhz()) { Units.mhz(it) }
        }
        group(R.string.g_cores) {
            for (k in 0 until cores) {
                val name = s(R.string.p_core, k) + (designs.getOrNull(k)?.let { ", $it" } ?: "")
                val range = if (max[k] > 0) s(R.string.p_core_note, Units.mhz(min[k]), Units.mhz(max[k])) else null
                if (now[k] > 0) num("cpu.$k", name, now[k], range, bar = if (max[k] > 0) now[k] / max[k] else Float.NaN) { Units.mhz(it) }
                else row("cpu.$k", name, range) { if (read("/sys/devices/system/cpu/cpu$k/online") == "0") s(R.string.p_core_off) else if (max[k] > 0) s(R.string.p_core_max, Units.mhz(max[k])) else s(R.string.hidden) }
            }
        }
        group(R.string.g_chip) {
            row("cpu.soc", R.string.p_soc) { if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != Build.UNKNOWN) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE }
            row("cpu.board", R.string.p_board) { Build.BOARD }
            row("cpu.count", R.string.p_count) { clusters() }
            row("cpu.governor", R.string.p_governor, R.string.p_governor_note) { read("/sys/devices/system/cpu/cpu0/cpufreq/scaling_governor") }
            row("cpu.abi", R.string.p_abi) { Build.SUPPORTED_ABIS.joinToString() }
            row("cpu.features", R.string.p_features) { read("/proc/cpuinfo")?.lines()?.firstOrNull { it.startsWith("Features") || it.startsWith("flags") }?.substringAfter(":")?.trim()?.split(" ")?.sorted()?.joinToString(" ") }
        }
        group(R.string.g_graphics) {
            row("gpu.name", R.string.p_gpu) { gpu?.renderer }
            row("gpu.vendor", R.string.p_gpu_vendor) { gpu?.vendor }
            row("gpu.gl", R.string.p_gl) { gpu?.version }
            row("gpu.vulkan", R.string.p_vulkan) {
                c.packageManager.systemAvailableFeatures.firstOrNull { it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION }?.version?.let { "${it shr 22}.${it shr 12 and 0x3ff}.${it and 0xfff}" }
            }
            row("gpu.texture", R.string.p_texture) { gpu?.texture?.takeIf { it > 0 }?.let { "$it × $it" } }
            row("gpu.ext", R.string.p_extensions) { gpu?.extensions?.toString() }
        }
    }

    @TargetApi(36)
    private fun headroom() {
        val m = c.getSystemService(SystemHealthManager::class.java)
        var gone = 0
        try { cpuRoom = m.getCpuHeadroom(CpuHeadroomParams.Builder().build()) } catch (e: UnsupportedOperationException) { gone++ } catch (e: Exception) { }
        try { gpuRoom = m.getGpuHeadroom(GpuHeadroomParams.Builder().build()) } catch (e: UnsupportedOperationException) { gone++ } catch (e: Exception) { }
        roomless = gone == 2
    }

    private fun gpuMhz(): Float? {
        for (p in GPU_FILES) read(p)?.trim()?.split(" ")?.firstOrNull()?.toFloatOrNull()?.takeIf { it > 0 }?.let { return if (it > 1e6f) it / 1e6f else if (it > 1e4f) it / 1000 else it }
        return null
    }

    /** "8: 4 up to 1.80 GHz, 4 up to 2.84 GHz" */
    private fun clusters(): String {
        val by = max.filter { it > 0 }.groupingBy { it }.eachCount().toSortedMap()
        return if (by.isEmpty()) "$cores" else "$cores: " + by.entries.joinToString { s(R.string.p_cluster, it.value, Units.mhz(it.key)) }
    }

    /** The kernel names each core's maker and design by number. */
    private fun designs(): List<String?> {
        val out = arrayOfNulls<String>(cores)
        var core = -1; var maker = 0
        for (l in read("/proc/cpuinfo")?.lines().orEmpty()) {
            val v = l.substringAfter(":", "").trim()
            when (l.substringBefore(":").trim()) {
                "processor" -> core = v.toIntOrNull() ?: -1
                "CPU implementer" -> maker = Integer.decode(v)
                "CPU part" -> if (core in out.indices) out[core] = NAMES[maker shl 16 or Integer.decode(v)]
            }
        }
        return out.toList()
    }

    override fun brief() = if (average.isNaN()) c.resources.getQuantityString(R.plurals.p_brief, cores, cores) else Units.mhz(average)

    override fun vitals(v: Vitals) {
        v.coreFreq = now.copyOf(); v.coreMax = max; v.cpuGhz = average / 1000
    }

    private companion object {
        val GPU_FILES = listOf("/sys/class/kgsl/kgsl-3d0/gpuclk", "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq", "/sys/kernel/gpu/gpu_clock", "/sys/class/misc/mali0/device/cur_freq", "/sys/class/misc/mali0/device/clock")
        val NAMES: Map<Int, String> = HashMap<Int, String>().apply {
            fun all(maker: Int, vararg p: Pair<Int, String>) = p.forEach { put(maker shl 16 or it.first, it.second) }
            all(0x41, 0xd03 to "Cortex-A53", 0xd04 to "Cortex-A35", 0xd05 to "Cortex-A55", 0xd07 to "Cortex-A57", 0xd08 to "Cortex-A72", 0xd09 to "Cortex-A73",
                0xd0a to "Cortex-A75", 0xd0b to "Cortex-A76", 0xd0d to "Cortex-A77", 0xd41 to "Cortex-A78", 0xd44 to "Cortex-X1", 0xd46 to "Cortex-A510",
                0xd47 to "Cortex-A710", 0xd48 to "Cortex-X2", 0xd4b to "Cortex-A78C", 0xd4d to "Cortex-A715", 0xd4e to "Cortex-X3", 0xd80 to "Cortex-A520",
                0xd81 to "Cortex-A720", 0xd82 to "Cortex-X4", 0xd85 to "Cortex-X925", 0xd87 to "Cortex-A725", 0xd8a to "C1-Nano", 0xd8b to "C1-Pro", 0xd8c to "C1-Ultra", 0xd90 to "C1-Premium")
            all(0x51, 0x001 to "Oryon", 0x800 to "Kryo 2xx Gold", 0x801 to "Kryo 2xx Silver", 0x802 to "Kryo 3xx Gold", 0x803 to "Kryo 3xx Silver", 0x804 to "Kryo 4xx Gold", 0x805 to "Kryo 4xx Silver")
            all(0x53, 0x001 to "Exynos M1", 0x002 to "Exynos M3", 0x003 to "Exynos M4", 0x004 to "Exynos M5")
        }
    }
}

/** Asks the graphics driver who it is, on a tiny canvas nobody sees. */
class Gpu(val renderer: String?, val vendor: String?, val version: String?, val extensions: Int, val texture: Int) {
    companion object {
        fun look(): Gpu? {
            val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val v = IntArray(2)
            if (!EGL14.eglInitialize(d, v, 0, v, 1)) return null
            val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            EGL14.eglChooseConfig(d, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, configs, 0, 1, n, 0)
            val cfg = configs[0] ?: return null
            val ctx = listOf(3, 2).map { EGL14.eglCreateContext(d, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, it, EGL14.EGL_NONE), 0) }
            val use = ctx.firstOrNull { it != EGL14.EGL_NO_CONTEXT } ?: return null
            val surface = EGL14.eglCreatePbufferSurface(d, cfg, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            try {
                EGL14.eglMakeCurrent(d, surface, surface, use)
                val t = IntArray(1); GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, t, 0)
                return Gpu(GLES20.glGetString(GLES20.GL_RENDERER), GLES20.glGetString(GLES20.GL_VENDOR), GLES20.glGetString(GLES20.GL_VERSION),
                    GLES20.glGetString(GLES20.GL_EXTENSIONS)?.trim()?.split(" ")?.size ?: 0, t[0])
            } finally {
                EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(d, surface)
                ctx.forEach { if (it != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(d, it) }
            }
        }
    }
}

class MemoryProbe(c: Context) : Probe(c) {
    private val am = c.getSystemService(android.app.ActivityManager::class.java)
    private val info = android.app.ActivityManager.MemoryInfo()

    override fun Out.fill() {
        am.getMemoryInfo(info)
        val m = HashMap<String, Long>()
        read("/proc/meminfo")?.lines()?.forEach { l -> l.substringAfter(":").trim().substringBefore(" ").toLongOrNull()?.let { m[l.substringBefore(":")] = it * 1024 } }
        fun line(id: String, label: Int, key: String, note: Int = 0) = num("memory.$id", label, m[key]?.toFloat(), note) { Units.mem(it.toLong()) }
        val used = info.totalMem - info.availMem

        group(R.string.g_now) {
            num("memory.used", R.string.m_used, used.toFloat(), level = if (info.lowMemory) Level.BAD else Level.NONE) { Units.mem(it.toLong()) }
            num("memory.available", R.string.m_available, info.availMem.toFloat(), R.string.m_available_note) { Units.mem(it.toLong()) }
            num("memory.percent", R.string.m_percent, used * 100f / info.totalMem, bar = used.toFloat() / info.totalMem) { Units.percent(it) }
            flag("memory.low", R.string.m_low, R.string.m_low_note) { info.lowMemory }
        }
        group(R.string.g_memory_total) {
            row("memory.total", R.string.m_total, R.string.m_total_note) { Units.mem(info.totalMem) }
            row("memory.sold", R.string.m_sold) { if (Build.VERSION.SDK_INT >= 34) Units.mem(info.advertisedMem) else null }
            row("memory.threshold", R.string.m_threshold, R.string.m_threshold_note) { Units.mem(info.threshold) }
            row("memory.page", R.string.m_page) { Units.mem(Os.sysconf(OsConstants._SC_PAGESIZE)) }
            row("memory.app", R.string.m_app) { "${am.memoryClass} MB" }
        }
        group(R.string.g_memory_use) {
            line("free", R.string.m_free, "MemFree", R.string.m_free_note); line("cached", R.string.m_cached, "Cached", R.string.m_cached_note)
            line("buffers", R.string.m_buffers, "Buffers"); line("active", R.string.m_active, "Active"); line("inactive", R.string.m_inactive, "Inactive")
            line("apps", R.string.m_anon, "AnonPages", R.string.m_anon_note); line("mapped", R.string.m_mapped, "Mapped"); line("shared", R.string.m_shmem, "Shmem")
            line("kernel", R.string.m_slab, "Slab"); line("dirty", R.string.m_dirty, "Dirty", R.string.m_dirty_note)
        }
        val swap = m["SwapTotal"] ?: 0
        if (swap > 0) group(R.string.g_swap) {
            num("memory.swapused", R.string.m_swap_used, (swap - (m["SwapFree"] ?: 0)).toFloat(), R.string.m_swap_note) { Units.mem(it.toLong()) }
            row("memory.swaptotal", R.string.m_swap_total) { Units.mem(swap) }
        }
    }

    override fun brief() = s(R.string.of, Units.mem(info.totalMem - info.availMem), Units.mem(info.totalMem))
    override fun vitals(v: Vitals) { v.memTotal = info.totalMem; v.memUsed = info.totalMem - info.availMem; v.memLow = info.lowMemory }
}

class StorageProbe(c: Context) : Probe(c) {
    override val every = 5000L
    private var total = 0L
    private var free = 0L

    override fun Out.fill() {
        val data = android.os.StatFs(android.os.Environment.getDataDirectory().path)
        val stats = c.getSystemService(android.app.usage.StorageStatsManager::class.java)
        total = safe { stats.getTotalBytes(android.os.storage.StorageManager.UUID_DEFAULT) } ?: data.totalBytes
        free = safe { stats.getFreeBytes(android.os.storage.StorageManager.UUID_DEFAULT) } ?: data.availableBytes
        val mounts = read("/proc/self/mounts")?.lines()?.map { it.split(" ") }?.filter { it.size > 3 }.orEmpty()

        group(R.string.g_internal) {
            num("disk.used", R.string.d_used, (total - free).toFloat()) { Units.disk(it.toLong()) }
            num("disk.free", R.string.d_free, free.toFloat(), R.string.d_free_note, if (free < total / 20) Level.BAD else if (free < total / 10) Level.WARN else Level.NONE) { Units.disk(it.toLong()) }
            num("disk.percent", R.string.d_percent, (total - free) * 100f / total, bar = (total - free).toFloat() / total) { Units.percent(it) }
            row("disk.total", R.string.d_total, R.string.d_total_note) { Units.disk(total) }
        }
        group(R.string.g_partitions) {
            row("disk.data", R.string.d_data) { s(R.string.d_free_of, Units.disk(data.availableBytes), Units.disk(data.totalBytes)) }
            for (p in listOf("/system", "/vendor", "/product", "/system_ext", "/odm")) row("disk.$p", p) {
                val f = android.os.StatFs(p); if (f.totalBytes <= 0 || (p != "/system" && mounts.none { it[1] == p })) null else Units.disk(f.totalBytes)
            }
            row("disk.fs", R.string.d_fs) { mounts.firstOrNull { it[1] == "/data" }?.get(2) }
            row("disk.block", R.string.d_block) { "${data.blockSizeLong} B" }
            row("disk.crypt", R.string.d_crypt) { when (c.getSystemService(android.app.admin.DevicePolicyManager::class.java).storageEncryptionStatus) { 5 -> s(R.string.d_crypt_user); 3, 4 -> s(R.string.yes); 1 -> s(R.string.no); else -> null } }
            row("disk.kind", R.string.d_kind) {
                val boot = SystemProps["ro.boot.bootdevice"] + SystemProps["ro.boot.boot_devices"]
                when { "ufs" in boot -> "UFS"; "mmc" in boot || "sdhci" in boot -> "eMMC"; else -> null }
            }
        }
        val sm = c.getSystemService(android.os.storage.StorageManager::class.java)
        for (dir in c.getExternalFilesDirs(null).filterNotNull().drop(1)) {
            val volume = sm.getStorageVolume(dir) ?: continue
            group(volume.getDescription(c)) {
                val f = android.os.StatFs(dir.path)
                num("disk.sd.used.${volume.uuid}", R.string.d_used, (f.totalBytes - f.availableBytes).toFloat()) { Units.disk(it.toLong()) }
                num("disk.sd.free.${volume.uuid}", R.string.d_free, f.availableBytes.toFloat()) { Units.disk(it.toLong()) }
                row("disk.sd.total.${volume.uuid}", R.string.d_total) { Units.disk(f.totalBytes) }
                flag("disk.sd.removable.${volume.uuid}", R.string.d_removable) { volume.isRemovable }
            }
        }
    }

    override fun brief() = s(R.string.d_brief, Units.disk(free))
    override fun vitals(v: Vitals) { v.diskTotal = total; v.diskUsed = total - free }
}
