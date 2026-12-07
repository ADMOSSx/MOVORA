package com.admoss.movora.core.bench

enum class DiagnosticStatus { OK, WARN, FAIL, INFO, SKIPPED }

data class DiagnosticItem(val name: String, val status: DiagnosticStatus, val detail: String)

/** The copyable text of the Sharing diagnostics screen, for bug reports and for checking a phone before a transfer. */
object DiagnosticsReport {
    fun format(device: String, androidVersion: String, generatedAt: String, items: List<DiagnosticItem>): String = buildString {
        appendLine("MOVORA sharing diagnostics")
        appendLine("Device: $device")
        appendLine("Android: $androidVersion")
        appendLine("Time: $generatedAt")
        appendLine("Summary: ${summary(items)}")
        appendLine()
        for (i in items) appendLine("[${i.status.name}] ${i.name}" + if (i.detail.isEmpty()) "" else ": ${i.detail}")
    }

    fun summary(items: List<DiagnosticItem>): String {
        if (items.isEmpty()) return "No checks were run"
        val ok = items.count { it.status == DiagnosticStatus.OK }
        val warn = items.count { it.status == DiagnosticStatus.WARN }
        val fail = items.count { it.status == DiagnosticStatus.FAIL }
        val skipped = items.count { it.status == DiagnosticStatus.SKIPPED }
        return listOfNotNull(
            if (ok > 0) "$ok OK" else null,
            if (warn > 0) "$warn warning${if (warn == 1) "" else "s"}" else null,
            if (fail > 0) "$fail failed" else null,
            if (skipped > 0) "$skipped skipped" else null,
        ).ifEmpty { listOf("information only") }.joinToString(" · ")
    }

    /** False when any check failed. */
    fun canShare(items: List<DiagnosticItem>): Boolean = items.none { it.status == DiagnosticStatus.FAIL }
}
