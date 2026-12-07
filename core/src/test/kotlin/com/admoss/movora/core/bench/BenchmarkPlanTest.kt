package com.admoss.movora.core.bench

import com.admoss.movora.core.storage.StorageMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class BenchmarkPlanTest {
    private val mib = 1024L * 1024

    @Test fun networkAndFullPhasesSweepStreamsChunksAndSuites() {
        val plan = BenchmarkPlan.sweep(listOf("AES", "CHACHA"), StorageMode.DIRECT)
        assertEquals(3 * 3 * 2, plan.count { it.phase == BenchPhase.NETWORK_ONLY })
        assertEquals(3 * 3 * 2, plan.count { it.phase == BenchPhase.FULL_PIPELINE })
    }

    @Test fun diskOnlyPhasesSweepChunkSizeOnly() {
        val plan = BenchmarkPlan.sweep(listOf("AES", "CHACHA"), StorageMode.STAGED)
        for (phase in listOf(BenchPhase.SENDER_DISK_READ, BenchPhase.RECEIVER_DISK_WRITE)) {
            val configs = plan.filter { it.phase == phase }
            assertEquals(3, configs.size)
            assertEquals(setOf(1 * mib, 4 * mib, 8 * mib), configs.map { it.chunkBytes }.toSet())
            assertTrue(configs.all { it.streams == 1 && it.tlsSuite == "n/a" })
        }
    }

    @Test fun everyPhaseAppearsAndNoConfigIsRepeated() {
        val plan = BenchmarkPlan.sweep(listOf("default"), StorageMode.DIRECT)
        assertEquals(BenchPhase.values().toSet(), plan.map { it.phase }.toSet())
        assertEquals(plan.size, plan.toSet().size)
        assertEquals(9 + 3 + 3 + 9, plan.size)
    }

    @Test fun streamsAreOneTwoAndFour() {
        val plan = BenchmarkPlan.sweep(listOf("default"), StorageMode.DIRECT)
        assertEquals(setOf(1, 2, 4), plan.filter { it.phase == BenchPhase.FULL_PIPELINE }.map { it.streams }.toSet())
    }

    @Test fun theStorageModeIsCarriedOnEveryConfig() {
        assertTrue(BenchmarkPlan.sweep(listOf("default"), StorageMode.STAGED).all { it.storageMode == StorageMode.STAGED })
    }

    @Test fun labelsAreHumanReadableAndUnique() {
        val plan = BenchmarkPlan.sweep(listOf("AES", "CHACHA"), StorageMode.DIRECT)
        assertEquals(plan.size, plan.map { it.label() }.toSet().size)
        assertTrue(plan.first { it.phase == BenchPhase.FULL_PIPELINE }.label().contains("MiB"))
    }
}
