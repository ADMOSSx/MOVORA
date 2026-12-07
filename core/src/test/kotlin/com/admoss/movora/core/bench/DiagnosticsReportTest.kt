package com.admoss.movora.core.bench

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Test

class DiagnosticsReportTest {
    private val items = listOf(
        DiagnosticItem("Wi-Fi hardware", DiagnosticStatus.OK, "present"),
        DiagnosticItem("Wi-Fi switch", DiagnosticStatus.FAIL, "Wi-Fi is off"),
        DiagnosticItem("Hotspot band", DiagnosticStatus.WARN, "2.4 GHz only"),
        DiagnosticItem("Receiver join", DiagnosticStatus.SKIPPED, "needs a second phone"),
        DiagnosticItem("Android", DiagnosticStatus.INFO, "16"),
    )

    @Test fun eachItemIsOneLineWithAStatusTag() {
        val lines = DiagnosticsReport.format("Pixel 9", "Android 16", "2026-12-06 10:00", items).lines()
        assertTrue("[OK] Wi-Fi hardware: present" in lines)
        assertTrue("[FAIL] Wi-Fi switch: Wi-Fi is off" in lines)
        assertTrue("[WARN] Hotspot band: 2.4 GHz only" in lines)
        assertTrue("[SKIPPED] Receiver join: needs a second phone" in lines)
        assertTrue("[INFO] Android: 16" in lines)
    }

    @Test fun theHeaderNamesTheDeviceAndTime() {
        val text = DiagnosticsReport.format("Pixel 9", "Android 16", "2026-12-06 10:00", items)
        assertTrue(text.startsWith("MOVORA sharing diagnostics"))
        assertTrue("Pixel 9" in text && "Android 16" in text && "2026-12-06 10:00" in text)
    }

    @Test fun itemOrderIsPreserved() {
        val body = DiagnosticsReport.format("D", "A", "T", items).lines().filter { it.startsWith("[") }
        assertEquals(items.map { it.name }, body.map { it.substringAfter("] ").substringBefore(":") })
    }

    @Test fun summaryCountsEachStatus() {
        assertEquals("1 OK · 1 warning · 1 failed · 1 skipped", DiagnosticsReport.summary(items))
        assertEquals("No checks were run", DiagnosticsReport.summary(emptyList()))
    }

    @Test fun pluralsFollowTheCounts() {
        val many = items + DiagnosticItem("x", DiagnosticStatus.WARN, "") + DiagnosticItem("y", DiagnosticStatus.FAIL, "")
        assertEquals("1 OK · 2 warnings · 2 failed · 1 skipped", DiagnosticsReport.summary(many))
    }

    @Test fun theVerdictIsReadyOnlyWhenNothingFailed() {
        assertTrue(DiagnosticsReport.canShare(items.filter { it.status != DiagnosticStatus.FAIL }))
        assertEquals(false, DiagnosticsReport.canShare(items))
    }

    @Test fun summaryLineIsIncludedInTheReport() {
        assertTrue("1 OK · 1 warning · 1 failed · 1 skipped" in DiagnosticsReport.format("D", "A", "T", items))
    }
}
