package io.github.andreiculeva.phonoscope.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.Section

/** One page of the app. [route] brings it back after Android has thrown the app out of memory. */
abstract class Screen(val a: MainActivity) {
    abstract val route: String
    /** What has to be sampled while this page is open. */
    open val sections: Set<Section> = emptySet()
    val view: View by lazy { build() }
    protected lateinit var scroll: ScrollView

    protected abstract fun build(): View
    /** Called after every sample. */
    open fun update() {}
    open fun leave() {}

    /** A bar that stays and a page that scrolls under it. */
    protected fun page(bar: View, content: Page.() -> Unit): View {
        scroll = ScrollView(a).apply {
            isFillViewport = true; clipToPadding = false; isVerticalScrollBarEnabled = false
            setOnApplyWindowInsetsListener { v, i -> v.setPadding(0, 0, 0, a.bottomInset(i) + dp(24)); i }
            addView(android.widget.FrameLayout(a).apply { addView(Page(a).apply(content), android.widget.FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER_HORIZONTAL)) })
        }
        return a.column {
            setBackgroundColor(Kit.c.ground)
            isClickable = true // Keeps taps from reaching the page below
            addView(bar, lp(MATCH, a.dp(60))); addView(scroll, lp(MATCH, 0, 1f))
        }
    }

    protected fun bar(title: String, vararg actions: View): LinearLayout = a.row(
        a.iconButton(R.drawable.ic_back, R.string.back) { a.pop() },
        a.label(title, 21f, Kit.bold).apply { setPadding(a.dp(4), 0, 0, 0); layoutParams = lp(0, WRAP, 1f); maxLines = 1; if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true },
        *actions,
    ).apply { setPadding(a.dp(8), 0, a.dp(8), 0) }

    protected fun heading(text: String) = a.label(text, 17f, Kit.bold, Kit.c.accent).apply { setPadding(a.dp(20), a.dp(30), a.dp(20), a.dp(6)); isAccessibilityHeading = true }
    protected fun words(text: String, dim: Boolean = true) = a.label(text, 15.5f, Kit.regular, if (dim) Kit.c.dim else Kit.c.ink).apply { setPadding(a.dp(20), 0, a.dp(20), 0); setLineSpacing(0f, 1.28f) }
}
