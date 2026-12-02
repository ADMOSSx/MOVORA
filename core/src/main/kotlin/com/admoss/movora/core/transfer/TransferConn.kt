package com.admoss.movora.core.transfer

import com.admoss.movora.core.wire.Frame
import com.admoss.movora.core.wire.FrameCodec
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import javax.net.ssl.SSLSocket

/** One TLS connection speaking frames. Writers are serialized; reading is done by a single thread. */
internal class Conn(val socket: SSLSocket) : Closeable {
    private val input = BufferedInputStream(socket.inputStream, 64 * 1024)
    private val output = BufferedOutputStream(socket.outputStream, 64 * 1024)

    fun send(frame: Frame) {
        synchronized(output) { FrameCodec.write(output, frame) }
    }

    fun read(): Frame = FrameCodec.read(input)

    /** Reads the next frame that is not a keep-alive. */
    fun readSkippingHeartbeats(): Frame {
        while (true) {
            val f = read()
            if (f !is Frame.Heartbeat) return f
        }
    }

    override fun close() {
        runCatching { socket.close() }
    }
}

/** Runs the state machine and tells the listener whenever the state actually changes. */
internal class SessionTracker(private val listener: TransferListener) {
    private val machine = TransferStateMachine()

    @Synchronized
    fun apply(event: TransferEvent): SessionState {
        val before = machine.state
        val after = machine.apply(event)
        if (after != before) listener.onState(after)
        return after
    }

    val state: SessionState @Synchronized get() = machine.state
}
