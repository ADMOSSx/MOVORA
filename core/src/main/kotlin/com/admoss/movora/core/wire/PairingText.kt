package com.admoss.movora.core.wire

/** Helpers for showing and typing the pairing text when the camera cannot scan the QR code. */
object PairingText {
    private val invisible = setOf('\u200B', '\u200C', '\u200D', '\uFEFF')

    /** Splits [text] into groups of [size] separated by spaces, which is easier to read and type. */
    fun group(text: String, size: Int): String = text.chunked(size).joinToString(" ")

    /** Removes spaces, line breaks and invisible characters that creep in when text is typed or pasted. */
    fun normalise(typed: String): String = typed.filter { !it.isWhitespace() && it !in invisible }
}
