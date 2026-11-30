package com.admoss.movora.core.wire

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.UTF_8
import java.util.Base64

class QrFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Everything the receiver needs to join the sender's hotspot and authenticate the sender. */
data class QrPayload(
    val version: Int,
    val ssid: String,
    val password: String,
    val security: String,
    val port: Int,
    val token: ByteArray,
    val certSpkiSha256: ByteArray,
    val addressHint: String?,
) {
    override fun equals(other: Any?) = other is QrPayload && version == other.version && ssid == other.ssid &&
        password == other.password && security == other.security && port == other.port &&
        token.contentEquals(other.token) && certSpkiSha256.contentEquals(other.certSpkiSha256) &&
        addressHint == other.addressHint

    override fun hashCode() = listOf(version, ssid, password, security, port, token.contentHashCode(), certSpkiSha256.contentHashCode(), addressHint).hashCode()

    // Never print the password or token.
    override fun toString() = "QrPayload(v$version, ssid=$ssid, port=$port)"
}

object QrPayloadCodec {
    private const val PREFIX = "MOVORA1:"
    const val SUPPORTED_VERSION = 1
    private const val TOKEN_BYTES = 16
    private const val FINGERPRINT_BYTES = 32

    fun encode(p: QrPayload): String {
        require(p.port in 1..65535) { "port out of range" }
        val bos = ByteArrayOutputStream()
        val d = DataOutputStream(bos)
        fun field(b: ByteArray) { require(b.size <= 255) { "field longer than 255 bytes" }; d.writeByte(b.size); d.write(b) }
        d.writeByte(p.version)
        field(p.ssid.toByteArray(UTF_8)); field(p.password.toByteArray(UTF_8)); field(p.security.toByteArray(UTF_8))
        d.writeShort(p.port)
        field(p.token); field(p.certSpkiSha256)
        field(p.addressHint?.toByteArray(UTF_8) ?: ByteArray(0))
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bos.toByteArray())
    }

    fun decode(text: String): QrPayload {
        val t = text.trim()
        if (!t.startsWith(PREFIX)) throw QrFormatException("not a MOVORA QR code")
        val raw = try {
            Base64.getUrlDecoder().decode(t.substring(PREFIX.length))
        } catch (e: IllegalArgumentException) {
            throw QrFormatException("QR payload is not valid", e)
        }
        try {
            val b = ByteBuffer.wrap(raw)
            fun field(): ByteArray = ByteArray(b.get().toInt() and 0xff).also { b.get(it) }
            val version = b.get().toInt() and 0xff
            if (version != SUPPORTED_VERSION) throw QrFormatException("unsupported QR version $version")
            val ssid = String(field(), UTF_8)
            val password = String(field(), UTF_8)
            val security = String(field(), UTF_8)
            val port = b.short.toInt() and 0xffff
            if (port == 0) throw QrFormatException("invalid port")
            val token = field()
            if (token.size != TOKEN_BYTES) throw QrFormatException("token must be $TOKEN_BYTES bytes")
            val spki = field()
            if (spki.size != FINGERPRINT_BYTES) throw QrFormatException("fingerprint must be $FINGERPRINT_BYTES bytes")
            val hint = field().takeIf { it.isNotEmpty() }?.let { String(it, UTF_8) }
            if (b.hasRemaining()) throw QrFormatException("unexpected trailing data")
            return QrPayload(version, ssid, password, security, port, token, spki, hint)
        } catch (e: BufferUnderflowException) {
            throw QrFormatException("QR payload is truncated", e)
        }
    }
}
