package com.admoss.movora.core.manifest

import com.admoss.movora.core.manifest.ManifestJson.asMap
import com.admoss.movora.core.manifest.ManifestJson.int
import com.admoss.movora.core.manifest.ManifestJson.list

/** The `.movora/series.json` file stored beside each series so a reinstall can rebuild the library exactly. */
object SeriesSidecar {
    private const val SIDECAR_VERSION = 1

    fun encode(series: ManifestSeries, files: List<ManifestFile>): String = MiniJson.write(
        linkedMapOf(
            "sidecarVersion" to SIDECAR_VERSION,
            "series" to ManifestJson.seriesToMap(series),
            "files" to files.map(ManifestJson::fileToMap),
        ),
    )

    fun decode(text: String): Pair<ManifestSeries, List<ManifestFile>> = ManifestJson.guarded {
        val root = asMap(MiniJson.parse(text), "sidecar")
        if (root.int("sidecarVersion") != SIDECAR_VERSION) throw ManifestFormatException("unsupported sidecar version")
        ManifestJson.seriesFromMap(asMap(root["series"], "series")) to
            root.list("files").map { ManifestJson.fileFromMap(asMap(it, "file")) }
    }
}
