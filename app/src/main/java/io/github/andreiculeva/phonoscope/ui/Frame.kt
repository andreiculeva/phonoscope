package io.github.andreiculeva.phonoscope.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.Section
import io.github.andreiculeva.phonoscope.core.text

/**
 * How the window is divided. A narrow one shows a single column. With more room the readings take
 * several, and on a big screen all pages are listed at the side, one touch away.
 */
data class Frame(val sidebar: Boolean, val columns: Int, val contentDp: Int) {
    val wide get() = columns > 1
    /** Width of one surface with readings on it. */
    val cardDp get() = if (wide) (contentDp - 16) / columns - 16 else minOf(contentDp, 640) - 32

    companion object {
        const val SIDE_DP = 272
        fun of(c: Configuration) = of(c.screenWidthDp, c.screenHeightDp)

        fun of(width: Int, height: Int): Frame {
            val sidebar = width >= 840 && height >= 480
            val content = if (sidebar) width - SIDE_DP else width
            return Frame(sidebar, if (content >= 1080) 3 else if (content >= 600) 2 else 1, content)
        }
    }
}

/**
 * Blocks in columns, each put where there is most room. Once placed a block stays in its column:
 * opening a reading pushes down what is under it and moves nothing else.
 */
@SuppressLint("ViewConstructor")
class Masonry(c: Context, private val columns: Int) : ViewGroup(c) {
    private var place = IntArray(0)

    init { setPadding(dp(8), 0, dp(8), 0) }

    override fun onViewAdded(v: View) { place = IntArray(0) }
    override fun onViewRemoved(v: View) { place = IntArray(0) }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val one = (width - paddingLeft - paddingRight) / columns
        val heights = IntArray(columns)
        val fresh = place.size != childCount
        if (fresh) place = IntArray(childCount)
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            v.measure(MeasureSpec.makeMeasureSpec(one, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            if (fresh) place[i] = heights.indices.minByOrNull { heights[it] } ?: 0
            heights[place[i]] += v.measuredHeight
        }
        setMeasuredDimension(width, (heights.maxOrNull() ?: 0) + paddingTop + paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val one = (width - paddingLeft - paddingRight) / columns
        val y = IntArray(columns) { paddingTop }
        for (i in 0 until childCount) {
            val v = getChildAt(i); val k = place[i]; val x = paddingLeft + k * one
            v.layout(x, y[k], x + one, y[k] + v.measuredHeight)
            y[k] += v.measuredHeight
        }
    }
}

/** All pages, always in sight. */
@SuppressLint("ViewConstructor")
class Sidebar(private val a: MainActivity) : LinearLayout(a) {
    private class Entry(val route: String, val row: View, val icon: android.widget.ImageView, val name: TextView)
    private val entries = ArrayList<Entry>()
    private val list = a.column { setPadding(dp(12), 0, dp(8), 0) }
    private lateinit var search: View
    private lateinit var settings: View

    init {
        orientation = VERTICAL
        search = a.iconButton(R.drawable.ic_search, R.string.search) { a.go(SearchScreen(a)) }
        settings = a.iconButton(R.drawable.ic_settings, R.string.settings) { a.go(SettingsScreen(a)) }
        addView(a.row(a.label(a.text(R.string.app_name), 22f, Kit.bold).apply { layoutParams = lp(0, WRAP, 1f) }, search, settings).apply { setPadding(dp(24), 0, dp(4), 0) }, lp(MATCH, dp(60)))
        add("home", R.drawable.ic_overview, R.string.overview) { HomeScreen(a) }
        for (s in Section.entries) add("section:${s.name}", s.icon, s.title) { SectionScreen(a, s) }
        addView(ScrollView(a).apply {
            isVerticalScrollBarEnabled = false; clipToPadding = false
            setOnApplyWindowInsetsListener { v, i -> v.setPadding(0, 0, 0, a.bottomInset(i) + dp(12)); i }
            addView(list)
        }, lp(MATCH, 0, 1f))
    }

    private fun add(route: String, icon: Int, title: Int, page: () -> Screen) {
        val image = a.icon(icon, Kit.c.dim); val name = a.label(a.text(title), 16f)
        val row = a.row(image, name) {
            image.layoutParams = lp(dp(24), dp(24), r = dp(14)); name.layoutParams = lp(0, WRAP, 1f)
            setPadding(dp(12), dp(10), dp(12), dp(10)); minimumHeight = dp(46)
            accessibilityDelegate = AsButton
            setOnClickListener { a.go(page()) }
        }
        entries += Entry(route, row, image, name)
        list.addView(row, lp(MATCH, WRAP, b = dp(2)))
    }

    /** Marks the page that is open. */
    fun select(route: String) {
        for (e in entries) {
            val on = e.route == route
            e.row.isSelected = on
            e.row.background = rippled(if (on) rounded(Kit.c.card, dpf(12f)) else null, dpf(12f))
            e.icon.imageTintList = android.content.res.ColorStateList.valueOf(if (on) Kit.c.accent else Kit.c.dim)
            e.name.typeface = if (on) Kit.semi else Kit.regular
        }
        for ((v, r) in listOf(search to "search", settings to "settings")) v.background = rippled(if (route == r) rounded(Kit.c.card, dpf(24f)) else null, dpf(24f))
    }
}
