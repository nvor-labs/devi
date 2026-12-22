package org.vorkinn.devi.devices

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory

private const val SSH_PORT = 22

/** The tablets' account for maintenance, which may do everything as root. */
private const val USER = "admin"
private val SIGN_IN_TIMEOUT = 5.seconds
private const val POLL_INTERVAL_MS = 20L
private const val MAX_BYTES = 20_000_000
private const val MAX_ERROR_BYTES = 2_000

private val ID = Regex("[0-9a-f]{12}")
private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

private const val ANOTHER_TABLETS = 90
private const val TOO_OLD = 91

/** What a channel's exit status is as long as the tablet hasn't sent one. */
private const val NO_EXIT_STATUS = -1

/** What a Pi says when it's asked for a picture of a tablet's screen. */
sealed interface TabletAnswer {
    class Picture(val png: ByteArray) : TabletAnswer

    /** It's the right one, but there is no picture. The [reason] is meant to be shown. */
    data class Failed(val reason: String) : TabletAnswer

    /** It's another tablet's Pi. */
    data object OtherTablet : TabletAnswer

    /** It couldn't be reached, didn't let Devi in or took too long. */
    data object Silent : TabletAnswer
}

/**
 * Takes pictures of the tablets' screens over Tailscale SSH, which lets Devi in for the machine it runs on, so there is
 * no key. The tablet has grim write the picture to the connection, and neither side keeps it.
 *
 * Which host answers isn't checked, as each tablet makes its own host key: Tailscale sees to that, and Devi has no
 * secret to give away.
 *
 * @param timeout how long signing in and taking the picture may take together
 * @param maxBytes the largest picture to take
 */
class TabletSsh(
    private val port: Int = SSH_PORT,
    private val timeout: Duration = 20.seconds,
    private val maxBytes: Int = MAX_BYTES,
) {
    private val log = LoggerFactory.getLogger(TabletSsh::class.java)

    /** Asks the Pi at [address] for a picture, if it's the one of the tablet [id]. */
    suspend fun screenshot(address: String, id: String): TabletAnswer {
        // It becomes a part of the command, so nothing else may.
        if (!ID.matches(id)) return TabletAnswer.OtherTablet
        // JSch blocks while it signs in and receives, and only stops when its socket is closed.
        val sockets = ClosableSocket()
        val session = session(address, sockets)
        val answer =
            withTimeoutOrNull(timeout) {
                val closing =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            awaitCancellation()
                        } finally {
                            sockets.close()
                        }
                    }
                try {
                    runInterruptible(Dispatchers.IO) {
                        session.connect(SIGN_IN_TIMEOUT.inWholeMilliseconds.toInt())
                        session.screenshot(id)
                    }
                } catch (e: JSchException) {
                    ensureActive()
                    log.warn("Couldn't ask {} for a screenshot: {}", address, e.message)
                    TabletAnswer.Silent
                } catch (e: IOException) {
                    ensureActive()
                    log.warn("Lost {} while it sent a screenshot: {}", address, e.message)
                    TabletAnswer.Silent
                } finally {
                    session.disconnect()
                    closing.cancel()
                }
            }
        if (answer == null) log.warn("{} took longer than {} for a screenshot", address, timeout)
        return answer ?: TabletAnswer.Silent
    }

    private fun session(address: String, sockets: SocketFactory): Session =
        JSch().getSession(USER, address, port).apply {
            setConfig("StrictHostKeyChecking", "no")
            setConfig("PreferredAuthentications", "none")
            setDaemonThread(true)
            setSocketFactory(sockets)
        }

    private fun Session.screenshot(id: String): TabletAnswer {
        val errors = FirstBytes(MAX_ERROR_BYTES)
        val channel = openChannel("exec") as ChannelExec
        channel.setCommand(command(id))
        channel.setErrStream(errors)
        val output = channel.inputStream
        channel.connect()
        val png = output.readNBytes(maxBytes + 1)
        if (png.size > maxBytes) return TabletAnswer.Failed("The tablet's screenshot is too large")
        // A lost connection closes it too, without an exit status.
        while (!channel.isClosed) Thread.sleep(POLL_INTERVAL_MS)
        return when (channel.exitStatus) {
            NO_EXIT_STATUS -> TabletAnswer.Silent
            ANOTHER_TABLETS -> TabletAnswer.OtherTablet
            TOO_OLD -> TabletAnswer.Failed("This tablet's version is too old to take screenshots")
            0 if png.isPng() -> TabletAnswer.Picture(png)
            else -> {
                log.warn("{} took no screenshot: {}", host, errors.toString().trim())
                TabletAnswer.Failed("The tablet couldn't take a screenshot. Its screen may be asleep")
            }
        }
    }
}

/** Opens a session's one socket, which [close] closes even while it's still connecting. */
private class ClosableSocket : SocketFactory, Closeable {
    private val socket = Socket()

    override fun createSocket(host: String, port: Int): Socket = socket.apply {
        connect(InetSocketAddress(host, port), SIGN_IN_TIMEOUT.inWholeMilliseconds.toInt())
    }

    override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()

    override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()

    override fun close() = socket.close()
}

/** Keeps the first [max] bytes and drops the others. */
private class FirstBytes(private val max: Int) : OutputStream() {
    private val kept = ByteArrayOutputStream()

    override fun write(byte: Int) = write(byteArrayOf(byte.toByte()), 0, 1)

    override fun write(bytes: ByteArray, offset: Int, length: Int) =
        kept.write(bytes, offset, minOf(length, max - kept.size()))

    override fun toString(): String = kept.toString(Charsets.UTF_8)
}

private const val STATE = "/home/kiosk/.local/state/the-max-mix"

/**
 * Writes a picture of the screen to standard output, if this is the Pi of the tablet [id].
 *
 * A tablet has another ID in each environment. registry.json has the one in production, and setup-done.json the one
 * with which it was last set up, which is that in dev once it has moved there. Either file can be missing. The ID is
 * one whole word of them, and the only other one is a longer secret. They and the screen belong to the kiosk's user,
 * hence sudo.
 */
private fun command(id: String) =
    "sudo grep -qswF $id $STATE/registry.json $STATE/setup-done.json || exit $ANOTHER_TABLETS; " +
        "test -x /usr/local/sbin/kiosk-screenshot || exit $TOO_OLD; " +
        "exec sudo /usr/local/sbin/kiosk-screenshot"

private fun ByteArray.isPng() = size > PNG_SIGNATURE.size && PNG_SIGNATURE.contentEquals(copyOf(PNG_SIGNATURE.size))
