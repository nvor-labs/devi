package org.vorkinn.devi

import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Forwards connections to [targetPort], and can cut the open ones or make them go silently dead. */
class TcpProxy(private val targetPort: Int) : AutoCloseable {

    private class Connection(val client: Socket, val server: Socket) {
        @Volatile var dead = false
    }

    private val listener = ServerSocket(0)
    private val connections = CopyOnWriteArrayList<Connection>()

    private val open = MutableStateFlow(0)

    val port: Int
        get() = listener.localPort

    /** How many connections the client still has open. */
    val openConnections: StateFlow<Int> = open

    init {
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val connection = Connection(listener.accept(), Socket("127.0.0.1", targetPort))
                    connections += connection
                    open.update { it + 1 }
                    pump(connection, connection.client, connection.server) { open.update { it - 1 } }
                    pump(connection, connection.server, connection.client)
                }
            }
        }
    }

    /** Closes the connections open now without a word from the server, as a killed process does. */
    fun cut() = connections.forEach {
        it.client.close()
        it.server.close()
    }

    /**
     * Closes the websockets open now with a "going away" close frame, as a restarting reverse proxy does. The server
     * behind it says nothing first.
     */
    fun goAway() = connections.forEach {
        it.dead = true
        // A final, unmasked close frame with status 1001.
        it.client.getOutputStream().write(byteArrayOf(0x88.toByte(), 2, 0x03, 0xE9.toByte()))
    }

    /** Stops forwarding on the connections open now, without closing them. Later connections work. */
    fun killSilently() = connections.forEach { it.dead = true }

    private fun pump(connection: Connection, from: Socket, to: Socket, onEnd: () -> Unit = {}) =
        thread(isDaemon = true) {
            runCatching {
                val buffer = ByteArray(8192)
                while (true) {
                    val count = from.getInputStream().read(buffer)
                    if (count < 0) break
                    if (!connection.dead) to.getOutputStream().write(buffer, 0, count)
                }
            }
            if (!connection.dead) runCatching { to.close() }
            onEnd()
        }

    override fun close() {
        listener.close()
        cut()
    }
}
