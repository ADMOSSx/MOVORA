package com.admoss.movora.data.saf

import com.admoss.movora.core.chunk.Sha256
import com.admoss.movora.core.storage.CopyingStorage
import com.admoss.movora.core.storage.FinalizationStorage
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

/** One folder of the user's library as core's finalization logic sees it. Blocking. */
class SafFolder(private val docs: SafDocs, private val dirDocId: String) : CopyingStorage {
    override fun listNames(): Set<String> = docs.list(dirDocId).map { it.name }.toSet()

    override fun sizeOf(name: String): Long? = docs.find(dirDocId, name)?.size?.takeIf { it >= 0 }

    override fun rename(from: String, to: String): Boolean {
        val entry = docs.find(dirDocId, from) ?: return false
        return try {
            docs.rename(entry.docId, to) != null
        } catch (e: Exception) {
            false
        }
    }

    override fun delete(name: String): Boolean {
        val entry = docs.find(dirDocId, name) ?: return false
        return docs.delete(entry.docId)
    }

    override fun sha256Of(name: String): String {
        val entry = docs.find(dirDocId, name) ?: throw FileNotFoundException(name)
        android.os.ParcelFileDescriptor.AutoCloseInputStream(docs.openFd(entry.docId, "r")).use { return hash(it) }
    }

    override fun copyFrom(source: FinalizationStorage, sourceName: String, targetName: String): Boolean {
        val local = source as? FileFolder ?: return false
        val docId = docs.createFile(dirDocId, targetName) ?: return false
        return try {
            FileInputStream(local.file(sourceName)).use { input ->
                android.os.ParcelFileDescriptor.AutoCloseOutputStream(docs.openFd(docId, "wt")).use { output ->
                    val buf = ByteArray(COPY_BUFFER)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                    }
                    output.flush()
                    output.fd.sync()
                }
            }
            true
        } catch (e: IOException) {
            false
        }
    }

    private companion object {
        const val COPY_BUFFER = 1024 * 1024
    }
}

/** The app-private staging folder used in STAGED mode. */
class FileFolder(private val dir: File) : FinalizationStorage {
    fun file(name: String) = File(dir, name)

    override fun listNames(): Set<String> = dir.list()?.toSet() ?: emptySet()
    override fun sizeOf(name: String): Long? = file(name).takeIf { it.isFile }?.length()
    override fun rename(from: String, to: String): Boolean = file(from).renameTo(file(to))
    override fun delete(name: String): Boolean = file(name).delete()
    override fun sha256Of(name: String): String = FileInputStream(file(name)).use { hash(it) }
}

private fun hash(input: InputStream): String {
    val digest = Sha256.newDigest()
    val buf = ByteArray(1024 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        digest.update(buf, 0, n)
    }
    return Sha256.toHex(digest.digest())
}
