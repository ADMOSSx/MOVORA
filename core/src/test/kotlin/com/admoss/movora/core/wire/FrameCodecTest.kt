package com.admoss.movora.core.wire

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.net.ProtocolException
import java.nio.ByteBuffer
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.jupiter.api.Test

class FrameCodecTest {
    private fun encode(vararg frames: Frame): ByteArray {
        val out = ByteArrayOutputStream()
        frames.forEach { FrameCodec.write(out, it) }
        return out.toByteArray()
    }

    private fun roundTrip(f: Frame): Frame = FrameCodec.read(ByteArrayInputStream(encode(f)))

    private fun raw(type: Int, payload: ByteArray, declaredLength: Int = payload.size + 1): ByteArray =
        ByteBuffer.allocate(5 + payload.size).putInt(declaredLength).put(type.toByte()).put(payload).array()

    @Test fun everyFrameTypeRoundTrips() {
        val token = ByteArray(16) { it.toByte() }
        val frames = listOf(
            Frame.Hello(1), Frame.AuthToken(token), Frame.StreamJoin(token.reversedArray()),
            Frame.Manifest("""{"x":"مسلسل"}"""), Frame.Have("f1", byteArrayOf(0b1010, 1, 2)),
            Frame.ChunkTable("f1", listOf("a".repeat(64), "b".repeat(64))), Frame.Chunk("f1", 7, byteArrayOf(1, 2, 3)),
            Frame.ChunkRequest("f1", 3), Frame.FileDone("f1", "c".repeat(64)), Frame.FileChanged("f1"),
            Frame.AllDone, Frame.Heartbeat, Frame.Error("E_AUTH", "رمز غير صحيح"),
        )
        frames.forEach { assertEquals(it, roundTrip(it), "round trip of $it") }
    }

    @Test fun helloCarriesTheChunkSizeTheSenderChose() {
        assertEquals(Frame.Hello(1, 4 * 1024 * 1024), roundTrip(Frame.Hello(1, 4 * 1024 * 1024)))
        assertEquals(0, (roundTrip(Frame.Hello(1)) as Frame.Hello).chunkSize)
    }

    @Test fun fourMiBChunkRoundTrips() {
        val data = Random(1).nextBytes(4 * 1024 * 1024)
        assertEquals(Frame.Chunk("file-1", 12, data), roundTrip(Frame.Chunk("file-1", 12, data)))
    }

    @Test fun twoFramesBackToBackAreReadInOrder() {
        val input = ByteArrayInputStream(encode(Frame.Heartbeat, Frame.FileChanged("z")))
        assertEquals(Frame.Heartbeat, FrameCodec.read(input))
        assertEquals(Frame.FileChanged("z"), FrameCodec.read(input))
    }

    @Test fun hugeDeclaredLengthIsRejectedWithoutAllocating() {
        val header = ByteBuffer.allocate(4).putInt(Int.MAX_VALUE).array()
        assertFailsWith<ProtocolException> { FrameCodec.read(ByteArrayInputStream(header)) }
    }

    @Test fun zeroAndNegativeLengthsAreRejected() {
        assertFailsWith<ProtocolException> { FrameCodec.read(ByteArrayInputStream(ByteBuffer.allocate(4).putInt(0).array())) }
        assertFailsWith<ProtocolException> { FrameCodec.read(ByteArrayInputStream(ByteBuffer.allocate(4).putInt(-5).array())) }
    }

    @Test fun truncatedStreamThrowsEof() {
        val bytes = encode(Frame.Manifest("hello world"))
        assertFailsWith<EOFException> { FrameCodec.read(ByteArrayInputStream(bytes.copyOf(bytes.size - 3))) }
        assertFailsWith<EOFException> { FrameCodec.read(ByteArrayInputStream(ByteArray(0))) }
    }

    @Test fun unknownTypeByteIsRejected() {
        assertFailsWith<ProtocolException> { FrameCodec.read(ByteArrayInputStream(raw(99, ByteArray(0)))) }
    }

    @Test fun stringLengthBeyondPayloadIsRejected() {
        val payload = ByteBuffer.allocate(8).putInt(1000).putInt(5).array() // claims a 1000-byte string
        assertFailsWith<ProtocolException> { FrameCodec.read(ByteArrayInputStream(raw(FrameCodec.TYPE_ERROR, payload))) }
    }

    @Test fun trailingBytesInPayloadAreRejected() {
        assertFailsWith<ProtocolException> { FrameCodec.read(ByteArrayInputStream(raw(FrameCodec.TYPE_HEARTBEAT, byteArrayOf(1)))) }
    }

    @Test fun writingAFrameLargerThanTheLimitIsRejected() {
        val tooBig = Frame.Chunk("f", 0, ByteArray(FrameCodec.MAX_FRAME_BYTES))
        assertFailsWith<IllegalArgumentException> { FrameCodec.write(ByteArrayOutputStream(), tooBig) }
    }
}
