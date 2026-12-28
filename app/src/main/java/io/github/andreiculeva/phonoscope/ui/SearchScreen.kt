package io.github.andreiculeva.phonoscope.ui

import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import io.github.andreiculeva.phonoscope.MainActivity
import io.github.andreiculeva.phonoscope.R
import io.github.andreiculeva.phonoscope.core.*
import java.text.Normalizer

class SearchScreen(a: MainActivity) : Screen(a) {
    override val route = "search"
    override val sections = Section.entries.toSet()
    private lateinit var field: EditText
    private lateinit var results: LinearLayout
    private lateinit var hint: TextView
    private var shape = "-"
    private val rows = HashMap<String, TextView>()

    override fun build(): View {
        field = EditText(a).apply {
            hint = a.text(R.string.search_hint); setHintTextColor(Kit.c.dim); setTextColor(Kit.c.ink); typeface = Kit.regular; textSize = 18f
            background = null; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(a.dp(4), 0, 0, 0)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
                override fun onTextChanged(s: CharSequence?, x: Int, y: Int, z: Int) {}
                override fun afterTextChanged(s: Editable?) = update()
            })
            setOnEditorActionListener { _, _, _ -> keyboard(false); true }
        }
        val back = if (a.frame.sidebar) View(a) else a.iconButton(R.drawable.ic_back, R.string.back) { a.pop() }
        val bar = a.row(back, field, a.iconButton(R.drawable.ic_close, R.string.clear) { field.setText(""); keyboard(true) }) { if (a.frame.sidebar) back.layoutParams = lp(dp(8), 1); field.layoutParams = lp(0, MATCH, 1f); setPadding(dp(8), 0, dp(8), 0) }
        val v = page(bar) {
            hint = words("").apply { setPadding(dp(32), dp(8), dp(32), dp(12)) }
            results = a.card()
            addView(hint); addView(results, side())
        }
        field.post { field.requestFocus(); keyboard(true) }
        return v
    }

    private fun keyboard(on: Boolean) {
        val im = a.getSystemService(InputMethodManager::class.java)
        if (on) im.showSoftInput(field, 0) else im.hideSoftInputFromWindow(field.windowToken, 0)
    }

    override fun leave() = keyboard(false)

    private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(MARKS, "").replace('‑', '-')

    override fun update() {
        val words = plain(field.text.toString()).split(" ").filter { it.isNotBlank() }
        val data = Engine.data
        val hits = if (words.isEmpty()) emptyList() else data.entries.sortedBy { it.key }.flatMap { (s, groups) ->
            groups.flatMap { g -> g.items.filter { it.ask == null }.filter { i -> val hay = plain("${a.text(s.title)} ${g.title} ${i.label} ${i.value}"); words.all { it in hay } }.map { Triple(s, g, it) } }
        }.let { l -> val best = l.filter { t -> words.all { it in plain(t.third.label) } }; best + (l - best.toSet()) }.take(80)
        val total = data.values.sumOf { g -> g.sumOf { it.items.size } }
        hint.show(if (words.isEmpty()) a.text(R.string.search_all, total) else if (hits.isEmpty()) a.text(R.string.search_none) else a.resources.getQuantityString(R.plurals.search_found, hits.size, hits.size))
        val now = hits.joinToString { it.third.id }
        if (now == shape) { for ((_, _, i) in hits) rows[i.id]?.show(i.shown); return }
        shape = now; rows.clear(); results.removeAllViews()
        results.visibility = if (hits.isEmpty()) View.GONE else View.VISIBLE
        for ((s, g, i) in hits) results.line(a.column {
            val value = a.label(i.shown, 16f, Kit.semi, if (i.kind == Kind.ESTIMATE) Kit.c.estimate else Kit.c.ink)
            rows[i.id] = value
            addView(a.label(i.label, 16f)); addView(value, lp(MATCH, WRAP, t = dp(4)))
            if (i.kind == Kind.ESTIMATE) addView(TagView(a).apply { show(i.kind) }, lp(WRAP, WRAP, t = dp(6)))
            addView(a.label(a.text(R.string.in_section, a.text(s.title), g.title), 14f, Kit.regular, Kit.c.dim), lp(MATCH, WRAP, t = dp(6)))
            setPadding(dp(16), dp(11), dp(16), dp(12)); background = rippled(); accessibilityDelegate = AsButton
            setOnClickListener { keyboard(false); a.push(SectionScreen(a, s, i.id)) }
        })
    }

    private companion object { val MARKS = Regex("\\p{Mn}+") }
}
