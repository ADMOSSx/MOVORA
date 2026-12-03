package com.admoss.movora.core.player

import java.util.Locale
import java.util.MissingResourceException

/** Human-readable audio/subtitle track names and language preference matching, kept free of Android types. */
object TrackLabels {
    /** "English (Stereo)", "Arabic (5.1)", or "Track 3" when nothing useful is known. Subtitle tracks pass channelCount = 0. */
    fun label(language: String?, label: String?, channelCount: Int, fallbackIndex: Int): String {
        val base = label?.trim()?.takeIf { it.isNotEmpty() } ?: languageName(language) ?: "Track $fallbackIndex"
        val layout = when (channelCount) {
            0 -> null
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> if (channelCount > 0) "$channelCount ch" else null
        }
        return if (layout == null) base else "$base ($layout)"
    }

    fun subtitleMime(extension: String): String? = when (extension.lowercase(Locale.ROOT)) {
        "srt" -> "application/x-subrip"
        "vtt" -> "text/vtt"
        "ass", "ssa" -> "text/x-ssa"
        else -> null
    }

    /** Index of the first track whose language matches [preferred] (compared by primary language), or null. */
    fun indexOfPreferred(languages: List<String?>, preferred: String?): Int? {
        val wanted = normalise(preferred) ?: return null
        return languages.indexOfFirst { normalise(it) == wanted }.takeIf { it >= 0 }
    }

    private fun languageName(code: String?): String? {
        val primary = primary(code) ?: return null
        val name = Locale(primary).getDisplayLanguage(Locale.ENGLISH)
        return if (name.isBlank() || name.equals(primary, ignoreCase = true)) primary.uppercase(Locale.ROOT) else name
    }

    private fun primary(code: String?): String? {
        val c = code?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.substringBefore('_') ?: return null
        return c.takeIf { it.isNotEmpty() && it != "und" }
    }

    /** Maps two- and three-letter codes onto the same value so "en" matches "eng". */
    private fun normalise(code: String?): String? {
        val p = primary(code) ?: return null
        return try {
            Locale(p).isO3Language.takeIf { it.isNotEmpty() } ?: p
        } catch (e: MissingResourceException) {
            p
        }
    }
}
