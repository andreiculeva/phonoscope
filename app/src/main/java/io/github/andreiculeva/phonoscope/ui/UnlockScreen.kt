package io.github.andreiculeva.phonoscope.ui

import android.graphics.Typeface
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import java.util.concurrent.TimeUnit

/** How to let the app read what Android shows only to a computer. */
class UnlockScreen(a: MainActivity) : Screen(a) {
    override val route = "unlock"
    override val listed = false
    override val sections = setOf(Section.HEAT)
    private lateinit var state: TextView
    private lateinit var steps: LinearLayout
    private lateinit var intro: View
    private lateinit var seeThem: View
    private var was: Boolean? = null

    override fun build(): View = page(bar(a.text(R.string.ask_unlock))) {
        state = a.label("", 16f, Kit.semi)
        seeThem = a.button(R.string.see_temperatures, true) { a.pop(); a.show(Section.HEAT) }
        intro = text(R.string.unlock_intro)
        addView(a.card { setPadding(dp(16), dp(16), dp(16), dp(16)); addView(state); addView(intro, lp(MATCH, WRAP, t = dp(8))); addView(seeThem, lp(WRAP, WRAP, t = dp(12))) }, side())
        steps = a.column()
        addView(steps)
        for ((title, how) in listOf(R.string.unlock_1 to R.string.unlock_1_how, R.string.unlock_2 to R.string.unlock_2_how, R.string.unlock_3 to R.string.unlock_3_how)) {
            steps.addView(group(a.text(title)))
            steps.addView(a.card {
                setPadding(dp(16), dp(16), dp(16), dp(16)); addView(text(how))
                if (title == R.string.unlock_3) {
                    command(R.string.for_windows, WINDOWS, true)
                    command(R.string.for_unix, UNIX, false)
                    addView(text(R.string.unlock_trouble), lp(MATCH, WRAP, t = dp(14)))
                }
            }, side())
        }
        if (SU.any { java.io.File(it).exists() }) {
            steps.addView(group(a.text(R.string.unlock_root)))
            steps.addView(a.card { setPadding(dp(16), dp(16), dp(16), dp(16)); addView(text(R.string.unlock_root_why)); addView(a.button(R.string.unlock_with_root) { root() }, lp(WRAP, WRAP, t = dp(12))) }, side())
        }
        steps.addView(words(a.text(R.string.unlock_safe)), lp(MATCH, WRAP, t = dp(8)))
    }

    private fun LinearLayout.command(where: Int, line: String, first: Boolean) {
        addView(a.label(a.text(where), 15f, Kit.semi), lp(MATCH, WRAP, t = dp(if (first) 16 else 22)))
        addView(a.label(line, 13.5f, Typeface.MONOSPACE).apply { background = rounded(Kit.c.ground, dpf(10f)); setPadding(dp(12), dp(12), dp(12), dp(12)); setTextIsSelectable(true); setLineSpacing(0f, 1.3f) }, lp(MATCH, WRAP, t = dp(8)))
        // It has to get to the computer, so sending comes before copying
        addView(a.row(a.button(R.string.send_command, first) { a.shareText(line) }, a.button(R.string.copy) { a.copy(a.text(where), line) }) { getChildAt(1).layoutParams = lp(WRAP, WRAP, l = dp(10)) }, lp(WRAP, WRAP, t = dp(10)))
    }

    private fun text(id: Int) = a.label(a.text(id), 15f, Kit.regular, Kit.c.dim).apply { setLineSpacing(0f, 1.3f) }

    private fun root() {
        Thread {
            safe { ProcessBuilder("su", "-c", GRANTS.joinToString("; ")).redirectErrorStream(true).start().also { p -> p.inputStream.bufferedReader().readText(); p.waitFor(20, TimeUnit.SECONDS) } }
            a.runOnUiThread { Engine.permissionsChanged(); update(); if (!Ask.UNLOCK.granted(a)) a.say(R.string.unlock_root_failed) }
        }.start()
    }

    override fun update() {
        val on = Ask.UNLOCK.granted(a)
        if (on == was) return
        if (was == false) Engine.permissionsChanged()
        was = on
        steps.visibility = if (on) View.GONE else View.VISIBLE
        intro.visibility = steps.visibility
        seeThem.visibility = if (on) View.VISIBLE else View.GONE
        if (on) scroll.scrollTo(0, 0)
        state.show(a.text(if (on) R.string.unlock_on else R.string.unlock_off))
        state.setTextColor(if (on) Kit.c.accent else Kit.c.ink)
    }

    companion object {
        private val SU = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/product/bin/su", "/debug_ramdisk/su")
        private val GRANTS = Ask.UNLOCK_PERMISSIONS.map { "pm grant io.github.andreiculeva.phonoscope $it" }
        private const val PLACE = "https://raw.githubusercontent.com/andreiculeva/phonoscope/main/unlock/unlock"
        const val WINDOWS = "irm $PLACE.ps1 | iex"
        const val UNIX = "curl -fsSL $PLACE.sh | bash"
    }
}
