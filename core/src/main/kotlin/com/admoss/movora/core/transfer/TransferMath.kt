package com.admoss.movora.core.transfer

import java.util.Locale
import kotlin.math.ceil

/** Number formatting for the transfer screen. Only measured values are ever formatted here; sizes use decimal units. */
object TransferMath {
    fun speedText(bytesPerSecond: Double): String =
        if (bytesPerSecond >= 100_000) String.format(Locale.ROOT, "%.1f MB/s", bytesPerSecond / 1_000_000.0)
        else "${maxOf(0L, (bytesPerSecond / 1000.0).toLong())} KB/s"

    fun bytesText(bytes: Long): String {
        if (bytes < 1000) return "${maxOf(0L, bytes)} B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes / 1000.0
        var unit = 0
        while (value >= 1000 && unit < units.lastIndex) {
            value /= 1000.0
            unit++
        }
        return String.format(Locale.ROOT, "%.1f %s", value, units[unit])
    }

    /** Whole seconds left at the current speed, rounded up; null while the speed is too low to say. */
    fun etaSeconds(remainingBytes: Long, bytesPerSecond: Double): Long? = when {
        remainingBytes <= 0 -> 0
        bytesPerSecond < 1000 -> null
        else -> ceil(remainingBytes / bytesPerSecond).toLong()
    }

    fun etaText(seconds: Long?): String = when {
        seconds == null -> "calculating…"
        seconds < 60 -> "under a minute"
        seconds < 3600 -> "${seconds / 60} min"
        else -> {
            val h = seconds / 3600
            val m = (seconds % 3600) / 60
            if (m == 0L) "$h h" else "$h h $m min"
        }
    }

    fun fraction(done: Long, total: Long): Float = if (total <= 0) 0f else (done.toDouble() / total).coerceIn(0.0, 1.0).toFloat()
}
