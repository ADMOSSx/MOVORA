package com.admoss.movora.core.transfer

/**
 * Measured throughput over a sliding window. The result is total bytes in the window divided by the full
 * window length, so it ramps up during the first window rather than overstating a short burst.
 * Time is supplied by the caller (monotonic milliseconds); queries never modify state.
 */
class SpeedMeter(private val windowMs: Long = 2000) {
    init {
        require(windowMs > 0) { "window must be positive" }
    }

    private val times = ArrayDeque<Long>()
    private val sizes = ArrayDeque<Long>()

    @Synchronized
    fun record(bytes: Long, nowMs: Long) {
        if (times.isNotEmpty() && times.last() == nowMs) {
            sizes[sizes.lastIndex] = sizes.last() + bytes
        } else {
            times.addLast(nowMs)
            sizes.addLast(bytes)
        }
        while (times.isNotEmpty() && times.first() <= nowMs - windowMs) {
            times.removeFirst(); sizes.removeFirst()
        }
    }

    @Synchronized
    fun bytesPerSecond(nowMs: Long): Double {
        var total = 0L
        for (i in times.indices) if (times[i] > nowMs - windowMs && times[i] <= nowMs) total += sizes[i]
        return total / (windowMs / 1000.0)
    }

    @Synchronized
    fun reset() {
        times.clear(); sizes.clear()
    }
}
