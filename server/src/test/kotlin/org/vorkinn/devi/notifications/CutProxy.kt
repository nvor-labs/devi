package org.vorkinn.devi.notifications

import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Passes connections on [port] to another, and can [cut] those it has without closing its port. */
class CutProxy(private val host: String, private val toPort: Int) : AutoCloseable {
    private val server = ServerSocket(0)
    private val sockets = CopyOnWriteArrayList<Socket>()
    private val accepted = AtomicInteger()

    val port: Int = server.localPort

    /** How many connections came in so far. */
    val connections: Int
        get() = accepted.get()

    init {
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val from = server.accept()
                    val to = Socket(host, toPort)
                    accepted.incrementAndGet()
                    sockets += listOf(from, to)
                    pass(from, to)
                    pass(to, from)
                }
            }
        }
    }

    private fun pass(from: Socket, to: Socket) {
        thread(isDaemon = true) {
            runCatching { from.getInputStream().copyTo(to.getOutputStream()) }
            runCatching { from.close() }
            runCatching { to.close() }
        }
    }

    fun cut() {
        sockets.forEach { runCatching { it.close() } }
        sockets.clear()
    }

    override fun close() {
        server.close()
        cut()
    }
}
