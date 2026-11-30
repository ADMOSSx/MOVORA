package com.admoss.movora.core.manifest

object NameSanitizer {
    private const val MAX_LENGTH = 200
    private const val MAX_EXTENSION = 10

    /** True for characters that must never appear in a path segment (controls, separators, reserved punctuation). */
    fun isIllegal(c: Char): Boolean = c < ' ' || c == '\u007f' || c in "/\\:*?\"<>|"

    fun sanitize(name: String): String {
        var s = buildString { name.forEach { append(if (isIllegal(it)) '_' else it) } }
        s = s.trim(' ').trimEnd('.', ' ')
        if (s.isEmpty()) return "_"
        if (s.length > MAX_LENGTH) {
            val dot = s.lastIndexOf('.')
            val ext = if (dot > 0 && s.length - dot <= MAX_EXTENSION) s.substring(dot) else ""
            var cut = MAX_LENGTH - ext.length
            if (cut > 0 && s[cut - 1].isHighSurrogate()) cut--
            s = s.substring(0, cut) + ext
        }
        return s
    }
}
