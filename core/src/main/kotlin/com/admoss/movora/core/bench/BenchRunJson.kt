package com.admoss.movora.core.bench

import com.admoss.movora.core.manifest.MiniJson
import com.admoss.movora.core.storage.StorageMode

/** One benchmark run per line, so a log can be appended to and a damaged line only loses itself. */
object BenchRunJson {
    fun encode(r: BenchRun): String = MiniJson.write(
        linkedMapOf(
            "phase" to r.config.phase.name, "streams" to r.config.streams, "chunkBytes" to r.config.chunkBytes,
            "suite" to r.config.tlsSuite, "storage" to r.config.storageMode.name, "role" to r.role, "band" to r.band,
            "screenOn" to r.screenOn, "bytes" to r.bytes, "millis" to r.millis,
        ),
    )

    fun decode(line: String): BenchRun? = try {
        @Suppress("UNCHECKED_CAST")
        val m = MiniJson.parse(line) as Map<String, Any?>
        BenchRun(
            BenchConfig(
                BenchPhase.valueOf(m["phase"] as String), (m["streams"] as Long).toInt(), m["chunkBytes"] as Long,
                m["suite"] as String, StorageMode.valueOf(m["storage"] as String),
            ),
            m["role"] as String, m["band"] as String?, m["screenOn"] as Boolean, m["bytes"] as Long, m["millis"] as Long,
        )
    } catch (e: Exception) {
        null
    }

    fun decodeAll(text: String): List<BenchRun> = text.lineSequence().filter { it.isNotBlank() }.mapNotNull { decode(it) }.toList()
}
