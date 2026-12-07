package com.admoss.movora.core.bench

import java.util.Locale

/** One measurement. [band] is only known on the sender; [screenOn] matters because screen-off can slow Wi-Fi. */
data class BenchRun(
    val config: BenchConfig,
    val role: String,
    val band: String?,
    val screenOn: Boolean,
    val bytes: Long,
    val millis: Long,
)

object BenchmarkCsv {
    private const val HEADER = "device,android,role,phase,streams,chunk_mib,tls_suite,storage_mode,band,screen_on,bytes,millis,mb_per_s"

    fun encode(device: String, androidVersion: String, runs: List<BenchRun>): String = buildString {
        append(HEADER).append('\n')
        for (r in runs) {
            val c = r.config
            val cells = listOf(
                device, androidVersion, r.role, c.phase.name, c.streams.toString(), (c.chunkBytes / (1024 * 1024)).toString(),
                c.tlsSuite, c.storageMode.name, r.band ?: "", r.screenOn.toString(), r.bytes.toString(), r.millis.toString(),
                mbPerSecond(r.bytes, r.millis)?.let { String.format(Locale.ROOT, "%.2f", it) } ?: "",
            )
            append(cells.joinToString(",") { escape(it) }).append('\n')
        }
    }

    /** Decimal megabytes per second, or null when no time was measured. */
    fun mbPerSecond(bytes: Long, millis: Long): Double? = if (millis <= 0) null else bytes / (millis / 1000.0) / 1_000_000.0

    /** Mean speed over the runs that have a measured time, or null when there are none. */
    fun average(runs: List<BenchRun>): Double? = runs.mapNotNull { mbPerSecond(it.bytes, it.millis) }.takeIf { it.isNotEmpty() }?.average()

    private fun escape(cell: String): String =
        if (cell.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + cell.replace("\"", "\"\"") + "\"" else cell
}
