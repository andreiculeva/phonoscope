package io.github.andreiculeva.phonoscope.ui

import android.graphics.Typeface
import android.view.View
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
    private lateinit var steps: Page
    private lateinit var seeThem: View
    private var was: Boolean? = null

    override fun build(): View = page(bar(a.getString(R.string.ask_unlock))) {
        state = a.label("", 18f, Kit.semi).apply { setPadding(dp(20), dp(8), dp(20), dp(12)) }
        addView(state)
        seeThem = a.button(R.string.see_temperatures, true) { a.pop(); a.show(Section.HEAT) }
        addView(seeThem, lp(WRAP, WRAP, l = dp(20), t = dp(4)))
        steps = Page(a)
        addView(steps)
        steps.guide()
    }

    private fun Page.guide() {
        addView(words(a.getString(R.string.unlock_intro), dim = false))
        addView(words(a.getString(R.string.unlock_safe)), lp(MATCH, WRAP, t = dp(10)))
        for ((title, text) in listOf(R.string.unlock_1 to R.string.unlock_1_how, R.string.unlock_2 to R.string.unlock_2_how, R.string.unlock_3 to R.string.unlock_3_how)) {
            addView(heading(a.getString(title))); addView(words(a.getString(text), dim = false))
        }
        addView(a.label(COMMAND, 14f, Typeface.MONOSPACE).apply { setBackgroundColor(Kit.c.tissue); setPadding(dp(20), dp(16), dp(20), dp(16)); setTextIsSelectable(true); setLineSpacing(0f, 1.3f) }, lp(MATCH, WRAP, t = dp(12)))
        addView(a.row(a.button(R.string.copy_command, true) { a.copy(a.getString(R.string.copy_command), COMMAND) }, a.button(R.string.send_command) { a.shareText(COMMAND) }) {
            getChildAt(1).layoutParams = lp(WRAP, WRAP, l = dp(12))
        }, lp(WRAP, WRAP, l = dp(20), t = dp(14)))
        addView(words(a.getString(R.string.unlock_trouble)), lp(MATCH, WRAP, t = dp(18)))
        if (SU.any { java.io.File(it).exists() }) {
            addView(heading(a.getString(R.string.unlock_root)))
            addView(words(a.getString(R.string.unlock_root_why), dim = false))
            addView(a.button(R.string.unlock_with_root) { root() }, lp(WRAP, WRAP, l = dp(20), t = dp(12)))
        }
    }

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
