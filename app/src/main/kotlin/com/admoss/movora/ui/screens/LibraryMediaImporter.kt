package com.admoss.movora.ui.screens

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.IOException
import java.security.MessageDigest

internal data class ShowImportResult(
    val title: String,
    val videoCount: Int,
    val supportFileCount: Int,
)

/**
 * Moves selected media into the library through SAF. Originals are deleted only after SHA-256 verification.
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
        var copyVerified = false

        try {
            copyAndVerify(source, target)
            copyVerified = true
            if (!DocumentsContract.deleteDocument(resolver, source)) {
                throw IOException("Movie added, but Android could not delete the original. Remove it manually only if you want to free the extra space.")
            }
        } catch (error: Exception) {
            if (!copyVerified) runCatching { DocumentsContract.deleteDocument(resolver, target) }
            throw error
        }
        return finalName.substringBeforeLast('.', finalName)
    }

    fun addShowFiles(showTitle: String, sources: List<Uri>): ShowImportResult {
        val title = safeName(showTitle.trim())
        require(title.isNotBlank() && title != "Media") { "Enter a show name." }
        val uniqueSources = sources.distinct()
        require(uniqueSources.isNotEmpty()) { "Select at least one episode file." }

        val selected = uniqueSources.map { uri ->
            val name = safeName(displayName(uri))
            require(extension(name) in SUPPORTED_EXTENSIONS) { "Unsupported file: $name" }
            uri to name
        }
        val videos = selected.count { extension(it.second) in VIDEO_EXTENSIONS }
        require(videos > 0) { "Select at least one supported video episode." }

        val root = destinationRoot()
        val folderName = uniqueName(root, title, directory = true)
        val showFolder = DocumentsContract.createDocument(
            resolver, root, DocumentsContract.Document.MIME_TYPE_DIR, folderName,
        ) ?: throw IOException("MOVORA could not create a show folder.")

        val createdFiles = mutableListOf<Uri>()
        var allVerified = false
        try {
            selected.forEach { (source, name) ->
                val targetName = uniqueName(showFolder, name)
                val target = DocumentsContract.createDocument(resolver, showFolder, mimeType(targetName), targetName)
                    ?: throw IOException("Could not create '$name' in the show folder.")
                createdFiles += target
                copyAndVerify(source, target)
            }
            allVerified = true

            val failedDeletes = selected.count { (source, _) ->
                !runCatching { DocumentsContract.deleteDocument(resolver, source) }.getOrDefault(false)
            }
            if (failedDeletes > 0) {
                return ShowImportResult(
                    "$folderName (originals kept: $failedDeletes)",
                    videos,
                    selected.size - videos,
                )
            }
            return ShowImportResult(folderName, videos, selected.size - videos)
        } catch (error: Exception) {
            if (!allVerified) {
                createdFiles.forEach { target -> runCatching { DocumentsContract.deleteDocument(resolver, target) } }
                runCatching { DocumentsContract.deleteDocument(resolver, showFolder) }
            }
            throw error
        }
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
        val sourceDirectories = mutableListOf<String>()
        collectFiles(sourceTree, sourceRootId, "", sourceFiles, sourceDirectories, mutableSetOf(), 0)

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

        var allFilesVerified = false
        try {
            val directories = mutableMapOf("" to showFolder)
            var supportCount = 0

            sourceFiles.sortedBy { it.relativePath }.forEach { file ->
                val segments = file.relativePath.split('/')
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
                copyAndVerify(source, target)

                if (extension(file.name) !in VIDEO_EXTENSIONS) supportCount++
            }
            // Keep every original until all selected files have copied and passed SHA-256 verification.
            allFilesVerified = true
            sourceFiles.forEach { file ->
                val original = DocumentsContract.buildDocumentUriUsingTree(sourceTree, file.documentId)
                if (!DocumentsContract.deleteDocument(resolver, original)) {
                    throw IOException("Show copied, but Android could not delete every original file. Check the source folder before removing anything manually.")
                }
            }
            sourceDirectories.asReversed().forEach { directoryId ->
                val directory = DocumentsContract.buildDocumentUriUsingTree(sourceTree, directoryId)
                runCatching { DocumentsContract.deleteDocument(resolver, directory) }
            }
            // Remove the selected show folder too when it is empty; providers may refuse non-empty folders.
            runCatching { DocumentsContract.deleteDocument(resolver, sourceRoot) }
            return ShowImportResult(showFolderName, videos, supportCount)
        } catch (error: Exception) {
            if (!allFilesVerified) runCatching { DocumentsContract.deleteDocument(resolver, showFolder) }
            throw error
        }
    }


    fun firstVideoUri(sourceTree: Uri): Uri? {
        val rootId = DocumentsContract.getTreeDocumentId(sourceTree)
        val files = mutableListOf<SourceFile>()
        collectFiles(sourceTree, rootId, "", files, mutableListOf(), mutableSetOf(), 0)
        val first = files.firstOrNull { extension(it.name) in VIDEO_EXTENSIONS } ?: return null
        return DocumentsContract.buildDocumentUriUsingTree(sourceTree, first.documentId)
    }

    fun saveMoviePoster(title: String, bytes: ByteArray) {
        val root = destinationRoot()
        val posterName = "$title.jpg"
        childUri(root, posterName)?.let { DocumentsContract.deleteDocument(resolver, it) }
        val target = DocumentsContract.createDocument(resolver, root, "image/jpeg", posterName)
            ?: throw IOException("Could not save the movie poster.")
        resolver.openOutputStream(target, "w")?.use { it.write(bytes) }
            ?: throw IOException("Could not write the movie poster.")
    }

    fun saveShowPoster(showTitle: String, bytes: ByteArray) {
        val root = destinationRoot()
        val folder = childUri(root, showTitle)
            ?: throw IOException("Could not find the show folder to save its poster.")
        childUri(folder, "poster.jpg")?.let { DocumentsContract.deleteDocument(resolver, it) }
        val target = DocumentsContract.createDocument(resolver, folder, "image/jpeg", "poster.jpg")
            ?: throw IOException("Could not save the show poster.")
        resolver.openOutputStream(target, "w")?.use { it.write(bytes) }
            ?: throw IOException("Could not write the show poster.")
    }

    private fun childUri(parent: Uri, name: String): Uri? {
        val parentId = DocumentsContract.getDocumentId(parent)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(destinationTree, parentId)
        resolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(1) == name) {
                    return DocumentsContract.buildDocumentUriUsingTree(destinationTree, cursor.getString(0))
                }
            }
        }
        return null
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
        directories: MutableList<String>,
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
                    directories += id
                    collectFiles(
                        tree,
                        id,
                        if (relativeDirectory.isEmpty()) safeName(name) else "$relativeDirectory/${safeName(name)}",
                        result,
                        directories,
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

    private fun copyAndVerify(source: Uri, target: Uri) {
        val copiedHash = MessageDigest.getInstance("SHA-256")
        val input = resolver.openInputStream(source) ?: throw IOException("Could not open the selected file.")
        val output = resolver.openOutputStream(target, "w") ?: throw IOException("Could not write into the library folder.")
        input.use { src ->
            output.use { dest ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val count = src.read(buffer)
                    if (count < 0) break
                    dest.write(buffer, 0, count)
                    copiedHash.update(buffer, 0, count)
                }
                dest.flush()
            }
        }
        val sourceHash = MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(source)?.use { src ->
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            while (true) {
                val count = src.read(buffer)
                if (count < 0) break
                sourceHash.update(buffer, 0, count)
            }
        } ?: throw IOException("Could not verify the original file.")
        if (!copiedHash.digest().contentEquals(sourceHash.digest())) {
            throw IOException("File verification failed. The original was kept safe.")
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
        const val COPY_BUFFER_SIZE = 256 * 1024
        val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "avi", "mov", "m4v", "wmv", "ts", "webm", "flv", "mpg", "mpeg", "m2ts")
        val SUPPORT_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "jpg", "jpeg", "png", "webp")
        val SUPPORTED_EXTENSIONS = VIDEO_EXTENSIONS + SUPPORT_EXTENSIONS
    }
}
