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
    override val sections = setOf(Section.HEAT)
    private lateinit var state: TextView
    private lateinit var steps: LinearLayout
    private lateinit var intro: View
    private lateinit var seeThem: View
    private var was: Boolean? = null

    override fun build(): View = page(bar(a.getString(R.string.ask_unlock))) {
        state = a.label("", 16f, Kit.semi)
        seeThem = a.button(R.string.see_temperatures, true) { a.pop(); a.show(Section.HEAT) }
        intro = text(R.string.unlock_intro)
        addView(a.card { setPadding(dp(16), dp(16), dp(16), dp(16)); addView(state); addView(intro, lp(MATCH, WRAP, t = dp(8))); addView(seeThem, lp(WRAP, WRAP, t = dp(12))) }, side())
        steps = a.column()
        addView(steps)
        for ((title, how) in listOf(R.string.unlock_1 to R.string.unlock_1_how, R.string.unlock_2 to R.string.unlock_2_how, R.string.unlock_3 to R.string.unlock_3_how)) {
            steps.addView(group(a.getString(title)))
            steps.addView(a.card {
                setPadding(dp(16), dp(16), dp(16), dp(16)); addView(text(how))
                if (title == R.string.unlock_3) {
                    addView(a.label(COMMAND, 13.5f, Typeface.MONOSPACE).apply { background = rounded(Kit.c.ground, dpf(10f)); setPadding(dp(12), dp(12), dp(12), dp(12)); setTextIsSelectable(true); setLineSpacing(0f, 1.3f) }, lp(MATCH, WRAP, t = dp(12)))
                    addView(a.button(R.string.copy_command, true) { a.copy(a.getString(R.string.copy_command), COMMAND) }, lp(MATCH, WRAP, t = dp(12)))
                    addView(a.button(R.string.send_command) { a.shareText(COMMAND) }, lp(MATCH, WRAP, t = dp(8)))
                    addView(text(R.string.unlock_trouble), lp(MATCH, WRAP, t = dp(14)))
                }
            }, side())
        }
        if (SU.any { java.io.File(it).exists() }) {
            steps.addView(group(a.getString(R.string.unlock_root)))
            steps.addView(a.card { setPadding(dp(16), dp(16), dp(16), dp(16)); addView(text(R.string.unlock_root_why)); addView(a.button(R.string.unlock_with_root) { root() }, lp(WRAP, WRAP, t = dp(12))) }, side())
        }
        steps.addView(words(a.getString(R.string.unlock_safe)), lp(MATCH, WRAP, t = dp(8)))
    }

    private fun text(id: Int) = a.label(a.getString(id), 15f, Kit.regular, Kit.c.dim).apply { setLineSpacing(0f, 1.3f) }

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
        state.show(a.getString(if (on) R.string.unlock_on else R.string.unlock_off))
        state.setTextColor(if (on) Kit.c.accent else Kit.c.ink)
    }

    companion object {
        private val SU = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/product/bin/su", "/debug_ramdisk/su")
        private val GRANTS = Ask.UNLOCK_PERMISSIONS.map { "pm grant io.github.andreiculeva.phonoscope $it" }
        /** One line, that Windows, macOS and Linux all take as it is. */
        val COMMAND = "adb shell \"${GRANTS.joinToString("; ")}\""
    }
}
