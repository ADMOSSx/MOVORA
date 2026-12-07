package com.admoss.movora.sharing

import android.content.Context
import com.admoss.movora.core.bench.BenchRun
import com.admoss.movora.core.bench.BenchRunJson
import java.io.File

/** Every completed transfer and local benchmark, one JSON line each, so speeds are only ever quoted from real measurements. */
class TransferLog(context: Context) {
    private val file = File(context.applicationContext.filesDir, "transfer-log.jsonl")

    @Synchronized fun append(run: BenchRun) {
        file.appendText(BenchRunJson.encode(run) + "\n")
    }

    @Synchronized fun all(): List<BenchRun> = if (file.exists()) BenchRunJson.decodeAll(file.readText()) else emptyList()

    @Synchronized fun clear() {
        file.delete()
    }
}
