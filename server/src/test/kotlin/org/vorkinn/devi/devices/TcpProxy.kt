package org.vorkinn.devi.devices

import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Forwards connections to [targetPort], and can break them in the ways a network does.
 *
 * @param onAccept called for each connection, before anything is forwarded
 */
class TcpProxy(private val targetPort: Int, private val onAccept: () -> Unit = {}) : AutoCloseable {
    private class Connection(val client: Socket, val server: Socket) {
        @Volatile var deaf = false
    }

    private val listener = ServerSocket(0)
    private val connections = CopyOnWriteArrayList<Connection>()

    /** Closes new connections at once. */
    @Volatile var refusing = false

    val port: Int
        get() = listener.localPort

    init {
        thread(isDaemon = true) { untilClosed { while (true) accept(listener.accept()) } }
    }

    private fun accept(client: Socket) {
        onAccept()
        if (refusing) {
            client.close()
            return
        }
        val connection = Connection(client, Socket("127.0.0.1", targetPort))
        connections += connection
        pump(connection, connection.client, connection.server)
        pump(connection, connection.server, connection.client)
    }

    /** Closes the connections open now. */
    fun cut() = connections.forEach {
        it.client.close()
        it.server.close()
    }

    /** Stops passing anything on over the connections open now, without closing them. Later ones work. */
    fun deafen() = connections.forEach { it.deaf = true }

    private fun pump(connection: Connection, from: Socket, to: Socket) =
        thread(isDaemon = true) {
            untilClosed {
                val buffer = ByteArray(8192)
                while (true) {
                    val count = from.getInputStream().read(buffer)
                    if (count < 0) break
                    if (!connection.deaf) to.getOutputStream().write(buffer, 0, count)
                }
            }
            if (!connection.deaf) to.close()
        }

    override fun close() {
        listener.close()
        cut()
    }
}

/** Runs [block], which ends when the socket it uses is closed. */
fun untilClosed(block: () -> Unit) {
    try {
        block()
    } catch (_: IOException) {
        // It has been closed.
    }
}
