package com.admoss.movora.sharing

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.admoss.movora.core.storage.StorageMode
import com.admoss.movora.core.storage.StorageVolumes
import java.io.File

/** Best-effort free space of the chosen library folder. Null when the platform does not tell us. */
object FreeSpace {
    fun availableBytes(context: Context, treeUri: Uri, mode: StorageMode, stagingDir: File): Long? {
        val destination = destination(context, treeUri)
        if (mode != StorageMode.STAGED) return destination
        val staging = runCatching { StatFs(stagingDir.apply { mkdirs() }.path).availableBytes }.getOrNull()
        return when {
            destination == null -> staging
            staging == null -> destination
            else -> minOf(destination, staging)
        }
    }

    private fun destination(context: Context, treeUri: Uri): Long? {
        val volume = StorageVolumes.volumeIdOf(DocumentsContract.getTreeDocumentId(treeUri)) ?: return null
        val dir: File? = when {
            StorageVolumes.isPrimary(volume) -> Environment.getExternalStorageDirectory()
            Build.VERSION.SDK_INT >= 30 -> (context.getSystemService(Context.STORAGE_SERVICE) as StorageManager)
                .storageVolumes.firstOrNull { it.uuid.equals(volume, ignoreCase = true) }?.directory
            else -> null
        }
        return dir?.let { runCatching { StatFs(it.path).availableBytes }.getOrNull() }
    }
}
