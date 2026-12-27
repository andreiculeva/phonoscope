package io.github.andreiculeva.phonoscope.core

import android.content.Context
import java.io.File

/** Phones differ wildly in what they allow. A value that cannot be read is a value that is not shown. */
inline fun <T> safe(block: () -> T): T? = try { block() } catch (e: Exception) { null } catch (e: LinkageError) { null }

fun read(path: String): String? = safe { File(path).readText().trim() }?.takeIf { it.isNotEmpty() }

/** Collects the readings of one section. */
class Out(val c: Context) {
    val groups = ArrayList<Group>()
    private var items = ArrayList<Item>()

    fun group(title: Int, block: () -> Unit) = group(c.getString(title), block)

    fun group(title: String, block: () -> Unit) {
        items = ArrayList()
        safe(block)
        if (items.isNotEmpty()) groups += Group(title, items)
        items = ArrayList()
    }

    /** Adds a line. The value is worked out inside, so that one that fails only loses its own line. */
    fun row(id: String, label: Int, note: Int = 0, secret: Boolean = false, est: Boolean = false, value: () -> String?) =
        row(id, c.getString(label), if (note == 0) null else c.getString(note), secret, est, value)

    fun row(id: String, label: String, note: String? = null, secret: Boolean = false, est: Boolean = false, value: () -> String?) {
        val v = safe(value)?.trim()
        if (!v.isNullOrEmpty()) items += Item(id, label, v, note = note, secret = secret, kind = if (est) Kind.ESTIMATE else Kind.PLAIN)
    }

    /** Adds a value that is worth a graph. */
    fun num(id: String, label: Int, v: Float?, note: Int = 0, level: Level = Level.NONE, est: Boolean = false, bar: Float = Float.NaN, fmt: (Float) -> String) =
        num(id, c.getString(label), v, if (note == 0) null else c.getString(note), level, est, bar, fmt)

    fun num(id: String, label: String, v: Float?, note: String? = null, level: Level = Level.NONE, est: Boolean = false, bar: Float = Float.NaN, fmt: (Float) -> String) {
        if (v == null || v.isNaN() || v.isInfinite()) return
        items += Item(id, label, fmt(v), v, fmt, level, note, kind = if (est) Kind.ESTIMATE else Kind.PLAIN, bar = bar)
    }

    fun flag(id: String, label: Int, note: Int = 0, value: () -> Boolean?) =
        row(id, label, note) { value()?.let { yes(it) } }

    fun add(item: Item) { items += item }

    fun ask(a: Ask) {
        if (!a.granted(c)) items += Item("ask.${a.name}", c.getString(a.title), "", note = c.getString(a.why), ask = a)
    }

    fun yes(b: Boolean): String = c.getString(if (b) io.github.andreiculeva.phonoscope.R.string.yes else io.github.andreiculeva.phonoscope.R.string.no)
}

/**
 * Reads one part of the phone. Everything here runs on the sampler thread, callbacks included,
 * so probes need no locks.
 */
abstract class Probe(val c: Context) {
    /** Reading more often than this, in milliseconds, brings nothing new. */
    open val every = 0L
    /** Set when the section moves too fast for the normal refresh. */
    open val fast = false
    private var last = 0L
    private var groups: List<Group> = emptyList()
    private var opened = false
    var fresh = false
        private set

    protected open fun open() {}
    protected open fun close() {}
    protected abstract fun Out.fill()
    /** A few words for the list of sections. */
    abstract fun brief(): String
    open fun vitals(v: Vitals) {}

    fun sample(now: Long): List<Group> {
        if (!opened) { opened = true; safe { open() } }
        fresh = groups.isEmpty() || now - last >= every
        if (fresh) {
            last = now
            val out = Out(c)
            safe { out.fill() }
            groups = out.groups
        }
        return groups
    }

    fun rest() { if (opened) { opened = false; safe { close() } } }

    /** Forgets what is cached, after a permission changed. */
    open fun reset() { rest(); last = 0; groups = emptyList() }

    protected fun s(id: Int, vararg a: Any): String = if (a.isEmpty()) c.getString(id) else c.getString(id, *a)
}
