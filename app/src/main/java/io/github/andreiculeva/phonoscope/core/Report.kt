package io.github.andreiculeva.phonoscope.core

import android.content.Context
import android.os.Build
import io.github.andreiculeva.phonoscope.R
import java.text.DateFormat
import java.util.Date

/** Everything as plain text, minus what would identify the phone or where it is. */
object Report {
    fun write(c: Context, data: Map<Section, List<Group>>): String = buildString {
        append("Phonoscope, ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        append(DateFormat.getDateTimeInstance().format(Date())).append('\n')
        for (s in Section.entries) {
            val groups = data[s] ?: continue
            append('\n').append(c.getString(s.title).uppercase()).append('\n')
            for (g in groups) {
                val shown = g.items.filter { !it.secret && it.ask == null }
                if (shown.isEmpty()) continue
                append('\n').append(g.title).append('\n')
                for (i in shown) append("  ").append(i.label).append(": ").append(i.shown.replace("\n", ", ")).append(if (i.kind == Kind.ESTIMATE) " (${c.getString(R.string.estimate)})" else "").append('\n')
            }
        }
        append('\n').append(c.getString(R.string.report_note)).append('\n')
    }
}
