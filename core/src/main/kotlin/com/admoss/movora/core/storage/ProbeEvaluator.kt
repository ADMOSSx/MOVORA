package com.admoss.movora.core.storage

enum class CollisionBehavior { FAILS, AUTO_RENAMES, OVERWRITES, UNKNOWN }

enum class StorageMode { DIRECT, STAGED, REJECTED }

/** What the on-device storage probe observed (spec 8.5). Collected on Android; decided here, where it can be tested. */
data class ProbeObservations(
    val canCreate: Boolean,
    val canWriteBack: Boolean,
    val canDelete: Boolean,
    val flagRename: Boolean,
    val nameKept: Boolean,
    val randomAccessOk: Boolean,
    val renameOk: Boolean,
    val renameVerifiedByListing: Boolean,
    val collision: CollisionBehavior,
)

object ProbeEvaluator {
    /**
     * REJECTED when even create/write/delete fail. DIRECT only when the provider advertises rename, keeps the requested
     * name, supports random-access writes, and the folder listing confirmed a rename. The folder listing decides whether
     * rename works: a call that returned nothing (or claimed failure) is not trusted either way. Collision behaviour is
     * recorded for diagnostics only; finalization never relies on overwriting.
     */
    fun evaluate(o: ProbeObservations): StorageMode = when {
        !o.canCreate || !o.canWriteBack || !o.canDelete -> StorageMode.REJECTED
        o.flagRename && o.nameKept && o.randomAccessOk && o.renameVerifiedByListing -> StorageMode.DIRECT
        else -> StorageMode.STAGED
    }
}
