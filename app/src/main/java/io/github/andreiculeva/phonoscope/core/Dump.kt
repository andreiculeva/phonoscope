package io.github.andreiculeva.phonoscope.core

import android.os.Debug
import android.os.ParcelFileDescriptor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A system service's own report, refreshed in the background. Android writes one for apps that
 * hold the DUMP permission, which only a computer or root can grant.
 */
class Dump(private val service: String, private val args: Array<String>, private val every: Long, private val until: (String) -> Boolean = { false }) {
    @Volatile var lines: List<String> = emptyList(); private set
    private val busy = AtomicBoolean()
    private var last = 0L

    fun refresh(now: Long) {
        if ((last != 0L && now - last < every) || !busy.compareAndSet(false, true)) return
        last = now
        POOL.execute {
            safe { fetch() }?.let { if (it.isNotEmpty()) lines = it }
            busy.set(false)
        }
    }

    fun clear() { lines = emptyList(); last = 0 }

    private fun fetch(): List<String> {
        val (from, to) = ParcelFileDescriptor.createPipe()
        val writer = Thread { to.use { safe { Debug.dumpService(service, it.fileDescriptor, args) } } }.apply { start() }
        val out = ArrayList<String>()
        ParcelFileDescriptor.AutoCloseInputStream(from).bufferedReader().use { r ->
            while (out.size < 4000) { val l = r.readLine() ?: break; out += l; if (until(l)) break }
        }
        writer.join(2000)
        return out
    }


    private companion object { val POOL = Executors.newCachedThreadPool() }
}
