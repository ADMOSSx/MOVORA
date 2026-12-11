package com.admoss.movora.ui.screens

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

/** Reads an embedded cover from a local video without any network service. */
internal fun extractEmbeddedPoster(context: Context, uri: Uri): ByteArray? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.embeddedPicture?.takeIf { it.isNotEmpty() }
    } catch (_: Exception) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}
