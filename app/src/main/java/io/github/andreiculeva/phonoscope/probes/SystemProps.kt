package io.github.andreiculeva.phonoscope.probes

import io.github.andreiculeva.phonoscope.core.safe

/** The phone's own list of properties, read once. Android leaves out what apps may not see. */
object SystemProps {
    private val all: Map<String, String> by lazy {
        val line = Regex("^\\[(.+?)]: \\[(.*)]$")
        safe { Runtime.getRuntime().exec(arrayOf("getprop")).inputStream.bufferedReader().readLines().mapNotNull { l -> line.find(l)?.let { it.groupValues[1] to it.groupValues[2] } }.toMap() } ?: emptyMap()
    }
    operator fun get(key: String): String = all[key].orEmpty()
}
