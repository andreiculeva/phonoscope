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
import android.text.Layout
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.core.Level
import io.github.andreiculeva.phonoscope.core.text

class Palette(
    /** Behind everything, and the surface that readings sit on. */
    val ground: Int, val card: Int,
    val ink: Int, val dim: Int, val line: Int,
    val accent: Int, val onAccent: Int, val trace: Int, val trace2: Int, val track: Int,
    /** Only ever used for values that were worked out and not measured. */
    val estimate: Int, val warn: Int, val bad: Int,
) {
    fun of(l: Level) = when (l) { Level.WARN -> warn; Level.BAD -> bad; else -> accent }

    companion object {
        private fun h(s: Long) = (0xFF000000 or s).toInt()
        val LIGHT = Palette(h(0xEEF2F2), h(0xFFFFFF), h(0x0F1B1F), h(0x55666C), h(0xE3E9E9), h(0x007A5A), Color.WHITE, h(0x00805F), h(0x2B62C4), h(0xD9E4E1), h(0x5A48C8), h(0x9A5200), h(0xBE2A1C))
        val DARK = Palette(h(0x0A1012), h(0x162024), h(0xEEF3F3), h(0x9DADB2), h(0x26333A), h(0x35C79F), h(0x06231B), h(0x1FA37F), h(0x5B93F0), h(0x25363A), h(0xA99CFF), h(0xF2A640), h(0xFF7A68))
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

    fun init(x: Context) {
        c = if (x.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) Palette.DARK else Palette.LIGHT
        if (::regular.isInitialized) return
        fun face(w: Int) = Typeface.Builder(x.assets, "fonts/public_sans.ttf").setFontVariationSettings("'wght' $w").setWeight(w).build() ?: Typeface.DEFAULT
        regular = face(400); semi = face(600); bold = face(700)
    }

    /** The digits large and what they count small, so that the number is what the eye finds. */
    fun figure(s: String, unit: Int = c.dim): CharSequence {
        if (s.none { it.isDigit() }) return SpannableString(s).apply { setSpan(RelativeSizeSpan(0.7f), 0, length, 0) }
        val out = SpannableString(s)
        var i = 0
        while (i < s.length) {
            if (s[i].isLetter() || s[i] in "°%/²") {
                val from = i
                while (i < s.length && (s[i].isLetter() || s[i] in "°%/²")) i++
                out.setSpan(RelativeSizeSpan(0.62f), from, i, 0); out.setSpan(ForegroundColorSpan(unit), from, i, 0)
            } else i++
        }
        return out
    }
}

/** Height for one line of text of this size at the reader's text size. */
fun Context.sp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics).toInt()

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

/**
 * One line that is never cut. A value too long for its place gets smaller, and stays at that size,
 * so that it does not grow and shrink with every reading.
 */
@SuppressLint("ViewConstructor")
class Fit(c: Context, private val base: Float, face: Typeface, color: Int = Kit.c.ink) : TextView(c) {
    /**
     * How much smaller it has to be for each width it was offered. A layout tries several before it
     * settles, and what one of them needed says nothing about the others.
     */
    private val scales = android.util.SparseArray<Float>()
    private var applied = 1f
    init {
        typeface = face; setTextColor(color); includeFontPadding = false; fontFeatureSettings = "tnum"
        setSingleLine(); ellipsize = null; setHorizontallyScrolling(false); textSize = base
    }
    override fun onMeasure(w: Int, h: Int) {
        val room = MeasureSpec.getSize(w) - paddingLeft - paddingRight
        var scale = 1f
        if (MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED && room > 0) {
            scale = scales.get(room, 1f)
            apply(scale)
            while (scale > 0.5f && Layout.getDesiredWidth(text, paint) > room) { scale -= 0.04f; apply(scale) }
            scales.put(room, scale)
        } else apply(scale)
        super.onMeasure(w, h)
    }
    private fun apply(scale: Float) { if (scale != applied) { applied = scale; setTextSize(TypedValue.COMPLEX_UNIT_SP, base * scale) } }
    /** The line keeps the height of its full size, so that shrinking moves nothing. */
    override fun getSuggestedMinimumHeight() = context.sp(base * 1.2f)
}

/** The surface that a group of readings sits on. */
fun Context.card(block: LinearLayout.() -> Unit = {}) = column { background = rounded(Kit.c.card, dpf(16f)); clipToOutline = true; block() }

fun Context.divider() = View(this).apply { setBackgroundColor(Kit.c.line) }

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
    contentDescription = context.text(description)
    background = rippled(null, dpf(24f))
    minimumWidth = dp(48); minimumHeight = dp(48)
    setOnClickListener { onClick() }
}

fun Context.button(text: Int, filled: Boolean = false, onClick: () -> Unit) = label(this@button.text(text), 16f, Kit.semi, if (filled) Kit.c.onAccent else Kit.c.accent).apply {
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

/** A page's content, no wider than reads well. */
@SuppressLint("ViewConstructor")
class Page(c: Context, private val widestDp: Int = 640) : LinearLayout(c) {
    init { orientation = VERTICAL }
    override fun onMeasure(w: Int, h: Int) {
        val max = dp(widestDp)
        super.onMeasure(if (MeasureSpec.getSize(w) > max) MeasureSpec.makeMeasureSpec(max, MeasureSpec.EXACTLY) else w, h)
    }
}
