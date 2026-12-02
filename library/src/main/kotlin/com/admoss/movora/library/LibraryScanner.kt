package com.admoss.movora.library

import android.content.Context
import android.net.Uri
import com.admoss.movora.core.manifest.ManifestFile
import com.admoss.movora.core.manifest.ManifestSeries
import com.admoss.movora.core.parse.LibraryGrouper
import com.admoss.movora.core.parse.ScannedFile
import com.admoss.movora.data.saf.SafDocs

class ScannedVideo(val file: ScannedFile, val docUri: Uri, val lastModifiedMs: Long)

class ScannedAux(val relativePath: String, val docUri: Uri)

class ScanResult(
    val videos: List<ScannedVideo>,
    val subtitles: List<ScannedAux>,
    val images: List<ScannedAux>,
    /** Sidecars with file paths already resolved against the library root. */
    val sidecars: List<Pair<ManifestSeries, List<ManifestFile>>>,
)

/** Walks the chosen folder with DocumentsContract queries. Blocking; call from a worker thread. */
class LibraryScanner(private val context: Context) {
    fun scan(treeUri: Uri): ScanResult {
        val docs = SafDocs(context, treeUri)
        val sidecarStore = SidecarStore(docs)
        val videos = ArrayList<ScannedVideo>()
        val subtitles = ArrayList<ScannedAux>()
        val images = ArrayList<ScannedAux>()
        val sidecars = ArrayList<Pair<ManifestSeries, List<ManifestFile>>>()

        val queue = ArrayDeque<Pair<String, String>>() // document id to relative path ("" for the root)
        queue.addLast(docs.rootDocId to "")
        while (queue.isNotEmpty()) {
            val (dirId, dirPath) = queue.removeFirst()
            for (e in docs.list(dirId)) {
                val path = if (dirPath.isEmpty()) e.name else "$dirPath/${e.name}"
                if (e.isDir) {
                    if (e.name == SidecarStore.META_DIR) {
                        sidecarStore.readInDir(e.docId)?.let { (series, files) ->
                            sidecars += series to LibraryGrouper.resolveSidecarPaths(dirPath, files)
                        }
                    } else if (!e.name.startsWith(".")) {
                        queue.addLast(e.docId to path)
                    }
                    continue
                }
                val ext = e.name.substringAfterLast('.', "").lowercase()
                val uri = docs.docUri(e.docId)
                when (ext) {
                    in VIDEO_EXTENSIONS -> videos += ScannedVideo(ScannedFile(path, maxOf(e.size, 0)), uri, e.lastModified)
                    in SUBTITLE_EXTENSIONS -> subtitles += ScannedAux(path, uri)
                    in IMAGE_EXTENSIONS -> images += ScannedAux(path, uri)
                }
            }
        }
        return ScanResult(videos, subtitles, images, sidecars)
    }

    companion object {
        val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "avi", "mov", "m4v", "wmv", "ts", "webm", "flv", "mpg", "mpeg", "m2ts")
        val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa")
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    }
}
