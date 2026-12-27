package io.github.andreiculeva.phonoscope.core

/** The last few minutes of one value. Written by the sampler, read by the graphs. */
class Ring(private val capacity: Int = 640) {
    private val at = LongArray(capacity)
    private val values = FloatArray(capacity)
    private var next = 0
    private var count = 0

    @Synchronized fun add(time: Long, value: Float) {
        at[next] = time; values[next] = value
        next = (next + 1) % capacity
        if (count < capacity) count++
    }

    /** Copies everything newer than [since] into the arrays, oldest first, and returns how many. */
    @Synchronized fun copy(since: Long, times: LongArray, out: FloatArray): Int {
        var n = 0
        for (i in 0 until count) {
            val j = (next - count + i + capacity) % capacity
            // One point older than the window, so that the line enters from the edge
            if (at[j] < since) { times[0] = at[j]; out[0] = values[j]; n = 1; continue }
            if (n < times.size) { times[n] = at[j]; out[n] = values[j]; n++ }
        }
        return n
    }

    @Synchronized fun size() = count
}

object History {
    private val rings = HashMap<String, Ring>()
    @Synchronized fun ring(id: String): Ring = rings.getOrPut(id) { Ring() }
    fun add(id: String, time: Long, value: Float) = ring(id).add(time, value)
}
