package io.github.andreiculeva.phonoscope.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.Section
import io.github.andreiculeva.phonoscope.core.text

/** One page of the app. [route] brings it back after Android has thrown the app out of memory. */
abstract class Screen(val a: MainActivity) {
    abstract val route: String
    /** Can be reached from the list at the side, and needs no way back when that is there. */
    open val listed = true
    /** What has to be sampled while this page is open. */
    open val sections: Set<Section> = emptySet()
    val view: View by lazy { build() }
    protected lateinit var scroll: ScrollView

    protected abstract fun build(): View
    /** Called after every sample. */
    open fun update() {}
    open fun leave() {}

    /** A bar that stays and a page that scrolls under it. */
    protected fun page(bar: View, full: Boolean = false, content: Page.() -> Unit): View {
        scroll = ScrollView(a).apply {
            isFillViewport = true; clipToPadding = false; isVerticalScrollBarEnabled = false
            setOnApplyWindowInsetsListener { v, i -> v.setPadding(0, 0, 0, a.bottomInset(i) + dp(24)); i }
            addView(android.widget.FrameLayout(a).apply { addView((if (full && a.frame.wide) Page(a, 1600) else Page(a)).apply(content), android.widget.FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER_HORIZONTAL)) })
        }
        return a.column {
            setBackgroundColor(Kit.c.ground)
            isClickable = true // Keeps taps from reaching the page below
            addView(bar, lp(MATCH, a.dp(60))); addView(scroll, lp(MATCH, 0, 1f))
        }
    }

    protected fun bar(title: String, vararg actions: View): LinearLayout = a.row {
        val back = !(a.frame.sidebar && listed)
        if (back) addView(a.iconButton(R.drawable.ic_back, R.string.back) { a.pop() })
        addView(a.label(title, 22f, Kit.bold).apply { setPadding(a.dp(if (back) 4 else 12), 0, 0, 0); isAccessibilityHeading = true }, lp(0, WRAP, 1f))
        actions.forEach { addView(it) }
        setPadding(a.dp(8), 0, a.dp(8), 0)
    }

    /** The name of a group, above its surface. */
    protected fun group(text: String) = a.label(text, 15f, Kit.semi, Kit.c.dim).apply { setPadding(a.dp(32), a.dp(18), a.dp(20), a.dp(9)); isAccessibilityHeading = true }
    /** A surface with its name above it, to be set in columns. */
    protected fun block(title: String?, card: View) = a.column {
        title?.let { addView(group(it).apply { setPadding(a.dp(24), a.dp(18), a.dp(12), a.dp(9)) }) }
        addView(card, lp(MATCH, WRAP, l = dp(8), r = dp(8), b = dp(12)))
    }
    protected fun words(text: String) = a.label(text, 15f, Kit.regular, Kit.c.dim).apply { setPadding(a.dp(32), 0, a.dp(32), 0); setLineSpacing(0f, 1.3f) }
    protected fun side() = lp(MATCH, WRAP, l = a.dp(16), r = a.dp(16), b = a.dp(12))
}
