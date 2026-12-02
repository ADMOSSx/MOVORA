package com.admoss.movora.core.manifest

data class ManifestLimits(
    val maxFiles: Int = 5000,
    val maxTotalBytes: Long = Long.MAX_VALUE,
    val maxPathLength: Int = 255,
)

sealed interface ManifestVerdict {
    object Ok : ManifestVerdict
    data class Rejected(val reason: String) : ManifestVerdict
}

/** The receiver treats the sender's manifest as untrusted input. */
object ManifestValidator {
    private val safeId = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val sha256 = Regex("^[0-9a-f]{64}$")

    fun validate(m: TransferManifest, freeBytes: Long, limits: ManifestLimits = ManifestLimits()): ManifestVerdict {
        reject(m.version != MANIFEST_VERSION) { "unsupported manifest version ${m.version}" }?.let { return it }
        reject(!safeId.matches(m.sessionId)) { "unsafe session id" }?.let { return it }
        reject(m.files.size > limits.maxFiles) { "too many files (${m.files.size} > ${limits.maxFiles})" }?.let { return it }

        val byId = HashMap<String, ManifestFile>()
        val paths = HashSet<String>()
        var total = 0L
        for (f in m.files) {
            reject(!safeId.matches(f.fileId)) { "unsafe file id" }?.let { return it }
            reject(byId.containsKey(f.fileId)) { "duplicate file id ${f.fileId}" }?.let { return it }
            pathProblem(f.relativePath, limits)?.let { return Rejected("invalid path: $it") }
            reject(!paths.add(f.relativePath)) { "duplicate path ${f.relativePath}" }?.let { return it }
            reject(f.sizeBytes < 0) { "negative size for ${f.fileId}" }?.let { return it }
            reject(!sha256.matches(f.sha256)) { "invalid sha256 hash for ${f.fileId}" }?.let { return it }
            total = try { Math.addExact(total, f.sizeBytes) } catch (e: ArithmeticException) { return Rejected("total size overflow") }
            byId[f.fileId] = f
        }
        reject(total > limits.maxTotalBytes) { "total size exceeds the allowed maximum" }?.let { return it }
        reject(total > freeBytes) { "not enough free space ($total bytes needed, $freeBytes available)" }?.let { return it }

        fun ref(id: String?, role: FileRole): ManifestVerdict? {
            if (id == null) return null
            val f = byId[id] ?: return Rejected("reference to unknown file $id")
            return if (f.role != role) Rejected("reference to $id has wrong role ${f.role}, expected $role") else null
        }
        for (s in m.series) {
            reject(s.title.isBlank()) { "series title is blank" }?.let { return it }
            ref(s.posterFileId, FileRole.POSTER)?.let { return it }
            val seen = HashSet<Pair<Int, Int>>()
            for (e in s.episodes) {
                reject(e.season < 0 || e.episode < 1) { "invalid season/episode ${e.season}/${e.episode}" }?.let { return it }
                reject(!seen.add(e.season to e.episode)) { "duplicate episode S${e.season}E${e.episode} in ${s.title}" }?.let { return it }
                ref(e.videoFileId, FileRole.VIDEO)?.let { return it }
                e.subtitleFileIds.forEach { id -> ref(id, FileRole.SUBTITLE)?.let { return it } }
            }
        }
        for (mv in m.movies) {
            reject(mv.title.isBlank()) { "movie title is blank" }?.let { return it }
            ref(mv.videoFileId, FileRole.VIDEO)?.let { return it }
            ref(mv.posterFileId, FileRole.POSTER)?.let { return it }
            mv.subtitleFileIds.forEach { id -> ref(id, FileRole.SUBTITLE)?.let { return it } }
        }
        return ManifestVerdict.Ok
    }

    private fun Rejected(reason: String) = ManifestVerdict.Rejected(reason)

    private inline fun reject(condition: Boolean, reason: () -> String): ManifestVerdict? =
        if (condition) ManifestVerdict.Rejected(reason()) else null

    private fun pathProblem(path: String, limits: ManifestLimits): String? {
        if (path.isEmpty()) return "empty"
        if (path.length > limits.maxPathLength) return "longer than ${limits.maxPathLength}"
        for (segment in path.split('/')) {
            if (segment.isEmpty()) return "empty segment in '$path'"
            if (segment == "." || segment == "..") return "dot segment in '$path'"
            if (segment.startsWith(".")) return "hidden segment in '$path'" // keeps the sender out of our internal .movora folder
            if (segment.any { NameSanitizer.isIllegal(it) }) return "illegal character in '$path'"
        }
        return null
    }
}
