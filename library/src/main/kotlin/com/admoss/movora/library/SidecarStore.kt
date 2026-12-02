package com.admoss.movora.library

import android.os.ParcelFileDescriptor
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.ManifestFormatException
import com.admoss.movora.core.manifest.ManifestSeries
import com.admoss.movora.core.manifest.SeriesSidecar
import com.admoss.movora.data.saf.SafDocs
import java.io.IOException

/**
 * Reads and writes `<series folder>/.movora/series.json`, the file that lets a reinstall rebuild the library exactly.
 * A torn write only makes the sidecar unreadable, which falls back to filename parsing. Blocking.
 */
class SidecarStore(private val docs: SafDocs) {
    /** Returns null when there is no sidecar or it is unreadable. */
    fun read(seriesDirDocId: String): Pair<ManifestSeries, List<ManifestFile>>? {
        val meta = docs.find(seriesDirDocId, META_DIR)?.takeIf { it.isDir } ?: return null
        val file = docs.find(meta.docId, FILE_NAME) ?: return null
        return readText(file.docId)?.let {
            try {
                SeriesSidecar.decode(it)
            } catch (e: ManifestFormatException) {
                null
            }
        }
    }

    fun readInDir(metaDirDocId: String): Pair<ManifestSeries, List<ManifestFile>>? {
        val file = docs.find(metaDirDocId, FILE_NAME) ?: return null
        return readText(file.docId)?.let {
            try {
                SeriesSidecar.decode(it)
            } catch (e: ManifestFormatException) {
                null
            }
        }
    }

    fun write(seriesDirDocId: String, series: ManifestSeries, files: List<ManifestFile>) {
        val metaId = docs.createDir(seriesDirDocId, META_DIR)
        val docId = docs.find(metaId, FILE_NAME)?.docId ?: docs.createFile(metaId, FILE_NAME, "application/json")
            ?: throw IOException("could not create $FILE_NAME")
        ParcelFileDescriptor.AutoCloseOutputStream(docs.openFd(docId, "wt")).use {
            it.write(SeriesSidecar.encode(series, files).toByteArray(Charsets.UTF_8))
            it.flush()
        }
    }

    private fun readText(docId: String): String? = try {
        ParcelFileDescriptor.AutoCloseInputStream(docs.openFd(docId, "r")).use { String(it.readBytes(), Charsets.UTF_8) }
    } catch (e: IOException) {
        null
    }

    companion object {
        const val META_DIR = ".movora"
        const val FILE_NAME = "series.json"
    }
}
