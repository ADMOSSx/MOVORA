package com.admoss.movora.core.storage

import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.transfer.FileJournal
import com.admoss.movora.core.transfer.FileState

class SimulatedCrash : RuntimeException("simulated crash")

/** Counts mutating operations in order; "crashes" before executing the crashAt-th one. */
class World(var crashAt: Int = -1) {
    var ops = 0
    val log = mutableListOf<String>()
    fun willCrashNext() = ops + 1 == crashAt
    fun tick(label: String) {
        ops++
        if (ops == crashAt) throw SimulatedCrash()
        log += label
    }
}

enum class RenameMode { NORMAL, ALTERS_NAME, FAILS_SILENTLY, LIES_ABOUT_FAILURE }

class FakeFs(
    val world: World,
    val files: MutableMap<String, ByteArray> = linkedMapOf(),
    var renameMode: RenameMode = RenameMode.NORMAL,
    var copyFails: Boolean = false,
) : CopyingStorage {
    override fun listNames(): Set<String> = files.keys.toSet()
    override fun sizeOf(name: String): Long? = files[name]?.size?.toLong()
    override fun sha256Of(name: String): String = Sha256.hex(files.getValue(name))

    override fun rename(from: String, to: String): Boolean {
        world.tick("rename:$from->$to")
        val data = files[from] ?: return false
        when (renameMode) {
            RenameMode.FAILS_SILENTLY -> return false
            RenameMode.LIES_ABOUT_FAILURE -> { files.remove(from); files[to] = data; return false }
            RenameMode.ALTERS_NAME -> { files.remove(from); files["$to~"] = data; return true }
            RenameMode.NORMAL -> {
                if (files.keys.any { it.equals(to, ignoreCase = true) }) return false
                files.remove(from); files[to] = data
                return true
            }
        }
    }

    override fun delete(name: String): Boolean {
        world.tick("delete:$name")
        return files.remove(name) != null
    }

    override fun copyFrom(source: FinalizationStorage, sourceName: String, targetName: String): Boolean {
        val data = (source as FakeFs).files.getValue(sourceName)
        val crashing = world.willCrashNext()
        if (crashing || copyFails) files[targetName] = data.copyOf(data.size / 2) // half-written file
        world.tick("copy:$sourceName->$targetName")
        if (copyFails) return false
        files[targetName] = data.copyOf()
        return true
    }
}

class FakeJournals(val world: World) : JournalStore {
    val saved = linkedMapOf<String, FileJournal>()
    override fun save(j: FileJournal) {
        world.tick("journal:${j.state}")
        saved[j.fileId] = j
    }
    override fun load(fileId: String): FileJournal? = saved[fileId]
}

class FakeCommit(val world: World) : CommitSink {
    val committed = linkedMapOf<String, String>()
    override fun commit(journal: FileJournal, actualName: String) {
        world.tick("commit:$actualName")
        committed[actualName] = journal.fileSha256
    }
}

fun bytesOf(seed: Int, size: Int = 1000) = ByteArray(size) { (it * 31 + seed).toByte() }

/** A one-chunk journal for [bytes], pointing at the desired final name. */
fun journalFor(bytes: ByteArray, fileId: String = "file-1", desired: String? = "S01E01.mkv", state: FileState = FileState.RECEIVING): FileJournal {
    val h = Sha256.hex(bytes)
    return FileJournal(fileId, bytes.size.toLong(), h, 4L * 1024 * 1024, listOf(h), byteArrayOf(1), state, desired, "key")
}
