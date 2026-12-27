package io.github.andreiculeva.phonoscope.core

import java.util.Locale
import kotlin.math.abs

/** Writes numbers the way people in the phone's language do. */
object Units {
    @Volatile var fahrenheit = false

    fun f(v: Float, digits: Int = 0): String = String.format(Locale.getDefault(), "%.${digits}f", v).let {
        // "-0" is not a number anyone wants to read
        if (it.trimStart('-', '0', '.', ',').isEmpty()) it.trimStart('-') else it.replace('-', '−')
    }
    private fun rest(v: Long, unit: String) = if (v == 0L) "" else " $v $unit"
    fun mah(v: Float): String = "${n(v.toLong())} mAh"
    fun n(v: Long): String = String.format(Locale.getDefault(), "%,d", v).replace('-', '−')

    fun temp(c: Float, digits: Int = 1): String = if (fahrenheit) "${f(c * 9 / 5 + 32, digits)} °F" else "${f(c, digits)} °C"
    fun tempDelta(c: Float): String = if (fahrenheit) "${f(c * 9 / 5, 1)} °F" else "${f(c, 1)} °C"

    fun watts(w: Float): String = "${f(abs(w), if (abs(w) < 9.95f) 2 else 1)} W"
    fun percent(v: Float, digits: Int = 0): String = "${f(v, digits)}%"
    fun ghz(g: Float): String = "${f(g, 2)} GHz"
    fun mhz(m: Float): String = ghz(m / 1000)

    /** Memory chips are sold in powers of 1024. */
    fun mem(b: Long): String = scaled(b.toDouble(), 1024.0)
    /** Storage is sold in powers of 1000, and Android's own settings count it that way. */
    fun disk(b: Long): String = scaled(b.toDouble(), 1000.0)
    /** Two units at most, so that the figure keeps its place from one second to the next. */
    fun rate(bytesPerSecond: Float): String = if (bytesPerSecond < 999_500) "${f(bytesPerSecond / 1000)} kB/s" else "${f(bytesPerSecond / 1e6f, 1)} MB/s"

    private fun scaled(b: Double, k: Double): String {
        var v = b; var i = 0
        val names = arrayOf("B", "kB", "MB", "GB", "TB")
        while (abs(v) >= k * 0.9995 && i < names.size - 1) { v /= k; i++ }
        return f(v.toFloat(), if (i >= 3 && abs(v) < 99.5) 1 else 0) + " " + names[i]
    }

    /** 3 d 4 h, 4 h 12 min, 12 min 5 s: the two units that matter. */
    fun span(ms: Long, coarse: Boolean = false): String {
        val s = ms / 1000
        return when {
            coarse && s < 3600 -> "${s / 60} min"
            s >= 86400 -> "${s / 86400} d" + rest(s % 86400 / 3600, "h")
            s >= 3600 -> "${s / 3600} h" + rest(s % 3600 / 60, "min")
            s >= 60 -> "${s / 60} min" + rest(s % 60, "s")
            else -> "$s s"
        }
    }
}
