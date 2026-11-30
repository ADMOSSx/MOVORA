package com.admoss.movora.core.chunk

import java.security.MessageDigest

object Sha256 {
    fun newDigest(): MessageDigest = MessageDigest.getInstance("SHA-256")

    fun hex(bytes: ByteArray, off: Int = 0, len: Int = bytes.size): String {
        val d = newDigest()
        d.update(bytes, off, len)
        return toHex(d.digest())
    }

    fun toHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xff
            sb.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0f])
        }
        return sb.toString()
    }
}
