package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.core.Level

/** The pink of heart-monitor paper, the green of scrubs, ink. */
class Palette(
    val ground: Int, val paper: Int, val fine: Int, val coarse: Int, val ink: Int, val dim: Int, val line: Int,
    val trace: Int, val trace2: Int, val accent: Int, val tissue: Int, val warn: Int, val bad: Int, val onAccent: Int,
) {
    fun of(l: Level) = when (l) { Level.WARN -> warn; Level.BAD -> bad; else -> trace }

    companion object {
        private fun h(s: Long) = (0xFF000000 or s).toInt()
        val LIGHT = Palette(h(0xF6F8F7), h(0xFDEDEB), h(0xF9DAD6), h(0xF1BBB5), h(0x10262C), h(0x50656C), h(0xDDE5E3),
            h(0x008266), h(0x4452C4), h(0x00715A), h(0xD0E8E1), h(0xA85800), h(0xC0281A), Color.WHITE)
        val DARK = Palette(h(0x0E1A1F), h(0x14282F), h(0x1A333B), h(0x2A4A53), h(0xEAF2F0), h(0x9CB1B6), h(0x22363D),
            h(0x1FA68F), h(0x8B93F2), h(0x4FCDB5), h(0x1B4145), h(0xF0A23A), h(0xFF7665), h(0x0E1A1F))
    }
}

object Kit {
    lateinit var c: Palette
        private set
    lateinit var regular: Typeface
        private set
    lateinit var semi: Typeface
        private set
    lateinit var bold: Typeface
        private set
    /** Narrow figures, so that long readings fit at a size worth reading. */
    lateinit var figures: Typeface
        private set

    fun init(x: Context) {
        c = if (x.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) Palette.DARK else Palette.LIGHT
        if (::regular.isInitialized) return
        fun face(file: String, w: Int) = Typeface.Builder(x.assets, "fonts/$file").setFontVariationSettings("'wght' $w").setWeight(w).build() ?: Typeface.DEFAULT
        regular = face("sofia.ttf", 420)
        semi = face("sofia.ttf", 620)
        bold = face("sofia.ttf", 760)
        figures = face("sofia_extra_condensed.ttf", 700)
    }
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dp(v: Int): Int = dp(v.toFloat())
fun View.dp(v: Int): Int = context.dp(v)
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density
fun View.dpf(v: Float): Float = context.dpf(v)

fun Context.label(text: CharSequence, size: Float, face: Typeface = Kit.regular, color: Int = Kit.c.ink) = TextView(this).apply {
    this.text = text
    textSize = size
    typeface = face
    setTextColor(color)
    includeFontPadding = false
    // Figures of equal width: a number that changes every second must not shake
    fontFeatureSettings = "tnum"
    setLineSpacing(0f, 1.15f)
}

fun TextView.show(s: CharSequence) { if (text.toString() != s.toString()) text = s }

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable = GradientDrawable().apply {
    setColor(color); cornerRadius = radius
    if (stroke > 0) setStroke(stroke, strokeColor)
}

fun rippled(content: Drawable? = null, radius: Float = 0f): Drawable =
    RippleDrawable(ColorStateList.valueOf(Kit.c.ink and 0xFFFFFF or 0x22000000), content, rounded(Color.WHITE, radius))

fun Context.icon(res: Int, color: Int = Kit.c.ink) = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(color)
    scaleType = ImageView.ScaleType.CENTER
}

fun Context.iconButton(res: Int, description: Int, onClick: () -> Unit) = icon(res).apply {
    contentDescription = context.getString(description)
    background = rippled(null, dpf(24f))
    minimumWidth = dp(48); minimumHeight = dp(48)
    setOnClickListener { onClick() }
}

fun Context.button(text: Int, filled: Boolean = false, onClick: () -> Unit) = label(getString(text), 16f, Kit.semi, if (filled) Kit.c.onAccent else Kit.c.accent).apply {
    gravity = Gravity.CENTER
    background = rippled(if (filled) rounded(Kit.c.accent, dpf(8f)) else rounded(0, dpf(8f), dp(1), Kit.c.accent), dpf(8f))
    setPadding(dp(18), dp(6), dp(18), dp(6))
    minHeight = dp(48)
    isFocusable = true
    accessibilityDelegate = AsButton
    setOnClickListener { onClick() }
}

/** Tells screen readers that a piece of text can be pressed. */
object AsButton : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info); info.className = "android.widget.Button"
    }
}

fun Context.row(vararg views: View, block: LinearLayout.() -> Unit = {}) = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    isBaselineAligned = false
    views.forEach { addView(it) }; block()
}

fun Context.column(vararg views: View, block: LinearLayout.() -> Unit = {}) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    views.forEach { addView(it) }; block()
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun lp(w: Int, h: Int, weight: Float = 0f, l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0) =
    LinearLayout.LayoutParams(w, h, weight).apply { setMargins(l, t, r, b) }

/** A column that stays readable on tablets. */
@SuppressLint("ViewConstructor")
class Page(c: Context) : LinearLayout(c) {
    init { orientation = VERTICAL }
    override fun onMeasure(w: Int, h: Int) {
        val max = dp(640)
        super.onMeasure(if (MeasureSpec.getSize(w) > max) MeasureSpec.makeMeasureSpec(max, MeasureSpec.EXACTLY) else w, h)
    }
}
