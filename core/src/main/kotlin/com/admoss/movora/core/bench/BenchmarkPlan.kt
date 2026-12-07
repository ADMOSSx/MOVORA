package com.admoss.movora.core.bench

import com.admoss.movora.core.storage.StorageMode

/** Where time goes in a transfer, measured separately so the real bottleneck can be found. */
enum class BenchPhase { NETWORK_ONLY, SENDER_DISK_READ, RECEIVER_DISK_WRITE, FULL_PIPELINE }

data class BenchConfig(
    val phase: BenchPhase,
    val streams: Int,
    val chunkBytes: Long,
    val tlsSuite: String,
    val storageMode: StorageMode,
) {
    fun label(): String {
        val mib = chunkBytes / (1024 * 1024)
        val name = when (phase) {
            BenchPhase.NETWORK_ONLY -> "Network only"
            BenchPhase.SENDER_DISK_READ -> "Sender disk read"
            BenchPhase.RECEIVER_DISK_WRITE -> "Receiver disk write"
            BenchPhase.FULL_PIPELINE -> "Full pipeline"
        }
        val streamsPart = if (phase == BenchPhase.NETWORK_ONLY || phase == BenchPhase.FULL_PIPELINE) " · $streams stream${if (streams == 1) "" else "s"}" else ""
        val suitePart = if (tlsSuite == "n/a") "" else " · $tlsSuite"
        return "$name$streamsPart · $mib MiB$suitePart"
    }
}

/**
 * The checklist of settings worth trying. Network and full-pipeline runs vary streams, chunk size and TLS suite; the
 * disk-only phases only depend on chunk size. The numbers that come out are measurements, never promises.
 */
object BenchmarkPlan {
    private val streamCounts = listOf(1, 2, 4)
    private val chunkSizes = listOf(1L, 4L, 8L).map { it * 1024 * 1024 }

    fun sweep(tlsSuites: List<String>, storageMode: StorageMode): List<BenchConfig> {
        val out = ArrayList<BenchConfig>()
        for (phase in BenchPhase.values()) {
            val usesNetwork = phase == BenchPhase.NETWORK_ONLY || phase == BenchPhase.FULL_PIPELINE
            if (usesNetwork) {
                for (s in streamCounts) for (c in chunkSizes) for (suite in tlsSuites) out += BenchConfig(phase, s, c, suite, storageMode)
            } else {
                for (c in chunkSizes) out += BenchConfig(phase, 1, c, "n/a", storageMode)
            }
        }
        return out
    }
}
