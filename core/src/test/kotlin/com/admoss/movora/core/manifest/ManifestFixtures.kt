package com.admoss.movora.core.manifest

object ManifestFixtures {
    val hash = "a".repeat(64)

    fun file(id: String, path: String, size: Long = 100L, role: FileRole = FileRole.VIDEO, sha: String = hash) =
        ManifestFile(id, path, size, sha, role)

    fun twoSeasons(): TransferManifest = TransferManifest(
        sessionId = "session-1",
        version = MANIFEST_VERSION,
        files = listOf(
            file("p1", "Show/poster.jpg", 50, FileRole.POSTER),
            file("v1", "Show/Season 01/S01E01.mkv", 1_000),
            file("sub1", "Show/Season 01/S01E01.srt", 10, FileRole.SUBTITLE),
            file("v2", "Show/Season 01/S01E02.mkv", 2_000),
            file("v3", "Show/Season 02/S02E01.mkv", 3_000),
        ),
        series = listOf(
            ManifestSeries(
                "Show", "p1", "Overview",
                listOf(
                    ManifestEpisode(1, 1, "Pilot", "v1", listOf("sub1")),
                    ManifestEpisode(1, 2, null, "v2", emptyList()),
                    ManifestEpisode(2, 1, null, "v3", emptyList()),
                ),
            ),
        ),
        movies = emptyList(),
    )

    fun withFiles(vararg extra: ManifestFile): TransferManifest {
        val m = twoSeasons()
        return m.copy(files = m.files + extra)
    }
}
