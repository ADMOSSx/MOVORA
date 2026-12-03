package com.admoss.movora.core.storage

/** Reads which storage volume a chosen folder lives on from its SAF tree document id (e.g. "primary:Movies"). */
object StorageVolumes {
    /** The text before the first colon, or null when the id has no usable volume part. */
    fun volumeIdOf(treeDocumentId: String): String? {
        val colon = treeDocumentId.indexOf(':')
        return if (colon > 0) treeDocumentId.substring(0, colon) else null
    }

    fun isPrimary(volumeId: String): Boolean = volumeId == "primary"
}
