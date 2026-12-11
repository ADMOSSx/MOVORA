package com.admoss.movora.ui.screens

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.IOException

internal data class ShowImportResult(
    val title: String,
    val videoCount: Int,
    val supportFileCount: Int,
)

/**
 * Copies user-selected media into the existing library folder through the Storage Access Framework.
 * Source files are streamed; they are never loaded fully into memory.
 */
internal class LibraryMediaImporter(
    private val resolver: ContentResolver,
    private val destinationTree: Uri,
) {
    fun addMovie(source: Uri): String {
        val fileName = safeName(displayName(source))
        require(extension(fileName) in VIDEO_EXTENSIONS) { "Choose a supported video file." }

        val rootUri = destinationRoot()
        val finalName = uniqueName(rootUri, fileName)
        val target = DocumentsContract.createDocument(
            resolver,
            rootUri,
            mimeType(finalName),
            finalName,
        ) ?: throw IOException("MOVORA could not create a file in your library folder.")

        try {
            copy(source, target)
        } catch (error: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, target) }
            throw error
        }
        return finalName.substringBeforeLast('.', finalName)
    }

    fun addShow(sourceTree: Uri): ShowImportResult {
        val sourceRootId = DocumentsContract.getTreeDocumentId(sourceTree)
        val destinationRootId = DocumentsContract.getTreeDocumentId(destinationTree)
        require(
            sourceTree.authority != destinationTree.authority || sourceRootId != destinationRootId,
        ) { "Choose a show folder, not your MOVORA library folder." }

        val sourceRoot = DocumentsContract.buildDocumentUriUsingTree(sourceTree, sourceRootId)
        val title = safeName(displayName(sourceRoot).ifBlank { "New Show" })
        val sourceFiles = mutableListOf<SourceFile>()
        collectFiles(sourceTree, sourceRootId, "", sourceFiles, mutableSetOf(), 0)

        val videos = sourceFiles.count { extension(it.name) in VIDEO_EXTENSIONS }
        require(videos > 0) {
            "No supported videos were found. Choose a show folder containing episode files."
        }

        val destinationRoot = destinationRoot()
        val showFolderName = uniqueName(destinationRoot, title, directory = true)
        val showFolder = DocumentsContract.createDocument(
            resolver,
            destinationRoot,
            DocumentsContract.Document.MIME_TYPE_DIR,
            showFolderName,
        ) ?: throw IOException("MOVORA could not create a show folder.")

        try {
            val directories = mutableMapOf("" to showFolder)
            var supportCount = 0

            sourceFiles.sortedBy { it.relativePath }.forEach { file ->
                val segments = file.relativePath.split('/')
                val parentPath = segments.dropLast(1).joinToString("/")
                var currentPath = ""
                var parentUri = showFolder

                for (segment in segments.dropLast(1)) {
                    currentPath = if (currentPath.isEmpty()) segment else "$currentPath/$segment"
                    parentUri = directories[currentPath] ?: run {
                        val created = DocumentsContract.createDocument(
                            resolver,
                            parentUri,
                            DocumentsContract.Document.MIME_TYPE_DIR,
                            safeName(segment),
                        ) ?: throw IOException("Could not create folder '$segment'.")
                        directories[currentPath] = created
                        created
                    }
                }

                val targetName = uniqueName(parentUri, safeName(file.name))
                val target = DocumentsContract.createDocument(
                    resolver,
                    parentUri,
                    mimeType(targetName),
                    targetName,
                ) ?: throw IOException("Could not create '${file.name}'.")
                val source = DocumentsContract.buildDocumentUriUsingTree(sourceTree, file.documentId)
                copy(source, target)

                if (extension(file.name) !in VIDEO_EXTENSIONS) supportCount++
            }
            return ShowImportResult(showFolderName, videos, supportCount)
        } catch (error: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, showFolder) }
            throw error
        }
    }

    private fun destinationRoot(): Uri {
        val rootId = DocumentsContract.getTreeDocumentId(destinationTree)
        return DocumentsContract.buildDocumentUriUsingTree(destinationTree, rootId)
    }

    private fun collectFiles(
        tree: Uri,
        directoryId: String,
        relativeDirectory: String,
        result: MutableList<SourceFile>,
        visited: MutableSet<String>,
        depth: Int,
    ) {
        require(depth <= MAX_DEPTH) { "The selected show folder is nested too deeply." }
        if (!visited.add(directoryId)) return

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, directoryId)
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0) ?: continue
                val name = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                if (name.startsWith(".")) continue
                val mime = cursor.getString(2).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    collectFiles(
                        tree,
                        id,
                        if (relativeDirectory.isEmpty()) safeName(name) else "$relativeDirectory/${safeName(name)}",
                        result,
                        visited,
                        depth + 1,
                    )
                } else if (extension(name) in SUPPORTED_EXTENSIONS) {
                    val relative = if (relativeDirectory.isEmpty()) safeName(name) else "$relativeDirectory/${safeName(name)}"
                    result += SourceFile(id, relative, safeName(name))
                }
            }
        } ?: throw IOException("Could not read the selected show folder.")
    }

    private fun uniqueName(parent: Uri, requested: String, directory: Boolean = false): String {
        val existing = childNames(parent)
        if (requested !in existing) return requested

        val dot = if (directory) -1 else requested.lastIndexOf('.')
        val stem = if (dot > 0) requested.substring(0, dot) else requested
        val suffix = if (dot > 0) requested.substring(dot) else ""
        var index = 2
        while ("$stem ($index)$suffix" in existing) index++
        return "$stem ($index)$suffix"
    }

    private fun childNames(parent: Uri): Set<String> {
        val id = DocumentsContract.getDocumentId(parent)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(destinationTree, id)
        val names = linkedSetOf<String>()
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) cursor.getString(0)?.let(names::add)
        } ?: throw IOException("Could not inspect the destination library folder.")
        return names
    }

    private fun displayName(uri: Uri): String {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.let { return it }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "Media"
    }

    private fun copy(source: Uri, target: Uri) {
        val input = resolver.openInputStream(source) ?: throw IOException("Could not open the selected file.")
        val output = resolver.openOutputStream(target, "w") ?: throw IOException("Could not write into the library folder.")
        input.use { src ->
            output.use { dest ->
                src.copyTo(dest, DEFAULT_BUFFER_SIZE)
                dest.flush()
            }
        }
    }

    private fun safeName(value: String): String =
        value.filter { it.code >= 32 && it != '/' && it != '\\' }.trim().trim('.').ifBlank { "Media" }

    private fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()

    private fun mimeType(name: String): String = when (extension(name)) {
        "mkv" -> "video/x-matroska"
        "mp4" -> "video/mp4"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "m4v" -> "video/x-m4v"
        "wmv" -> "video/x-ms-wmv"
        "ts", "m2ts" -> "video/mp2t"
        "webm" -> "video/webm"
        "flv" -> "video/x-flv"
        "mpg", "mpeg" -> "video/mpeg"
        "srt", "ass", "ssa" -> "text/plain"
        "vtt" -> "text/vtt"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
    }

    private data class SourceFile(val documentId: String, val relativePath: String, val name: String)

    private companion object {
        const val MAX_DEPTH = 24
        val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "avi", "mov", "m4v", "wmv", "ts", "webm", "flv", "mpg", "mpeg", "m2ts")
        val SUPPORT_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "jpg", "jpeg", "png", "webp")
        val SUPPORTED_EXTENSIONS = VIDEO_EXTENSIONS + SUPPORT_EXTENSIONS
    }
}
