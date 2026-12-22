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
private const val USER = "nikolai"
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

/** What a Pi says when it's asked for something of a tablet. */
sealed interface TabletAnswer<out T> {
    /** It's the right one. */
    sealed interface FromTheTablet<out T> : TabletAnswer<T>

    class Given<T>(val value: T) : FromTheTablet<T>

    /** It couldn't do it. The [reason] is meant to be shown. */
    data class Failed(val reason: String) : FromTheTablet<Nothing>

    /** It's another tablet's Pi. */
    data object OtherTablet : TabletAnswer<Nothing>

    /** It couldn't be reached, didn't let Devi in or took too long. */
    data object Silent : TabletAnswer<Nothing>
}

/**
 * Takes pictures of the tablets' screens and has them check for updates over Tailscale SSH, which lets Devi in for the
 * machine it runs on, so there is no key. The tablet has grim write the picture to the connection, and neither side
 * keeps it.
 *
 * Which host answers isn't checked, as each tablet makes its own host key: Tailscale sees to that, and Devi has no
 * secret to give away.
 *
 * @param timeout how long signing in and taking the picture may take together
 * @param maxBytes the largest picture to take
 * @param updateTimeout how long signing in and checking for an update may take together
 */
class TabletSsh(
    private val port: Int = SSH_PORT,
    private val timeout: Duration = 20.seconds,
    private val maxBytes: Int = MAX_BYTES,
    private val updateTimeout: Duration = 75.seconds,
) {
    private val log = LoggerFactory.getLogger(TabletSsh::class.java)

    /** Asks the Pi at [address] for a picture, if it's the one of the tablet [id]. */
    suspend fun screenshot(address: String, id: String): TabletAnswer<ByteArray> =
        ask(address, id, timeout, "take screenshots", SCREENSHOT) { png, errors ->
            if (png != null && png.isPng()) {
                TabletAnswer.Given(png)
            } else {
                log.warn("{} took no screenshot: {}", address, errors)
                TabletAnswer.Failed("The tablet couldn't take a screenshot. Its screen may be asleep")
            }
        }

    /** Has the Pi at [address] check for an update and install it, if it's the one of the tablet [id]. */
    suspend fun checkForUpdate(address: String, id: String): TabletAnswer<UpdateResult> =
        ask(address, id, updateTimeout, "check for updates", CHECK_FOR_UPDATE) { report, errors ->
            if (report == null) {
                log.warn("{} didn't start its update: {}", address, errors)
                TabletAnswer.Failed("The tablet couldn't start the check")
            } else {
                if (errors.isNotEmpty()) log.warn("{} complained while it checked for an update: {}", address, errors)
                TabletAnswer.Given(updateResult(report.decodeToString()))
            }
        }

    /**
     * Has the Pi at [address] run [command], if it's the one of the tablet [id].
     *
     * @param what the tablet may be too old for
     * @param read what the command's output means, which is null if it failed, given the start of what it complained of
     */
    private suspend fun <T> ask(
        address: String,
        id: String,
        timeout: Duration,
        what: String,
        command: String,
        read: (output: ByteArray?, errors: String) -> TabletAnswer<T>,
    ): TabletAnswer<T> {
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
                        session.run("${onlyOn(id)} $command", what, read)
                    }
                } catch (e: JSchException) {
                    ensureActive()
                    log.warn("Couldn't ask {} to {}: {}", address, what, e.message)
                    TabletAnswer.Silent
                } catch (e: IOException) {
                    ensureActive()
                    log.warn("Lost {} while it was to {}: {}", address, what, e.message)
                    TabletAnswer.Silent
                } finally {
                    session.disconnect()
                    closing.cancel()
                }
            }
        if (answer == null) log.warn("{} took longer than {} to {}", address, timeout, what)
        return answer ?: TabletAnswer.Silent
    }

    private fun session(address: String, sockets: SocketFactory): Session =
        JSch().getSession(USER, address, port).apply {
            setConfig("StrictHostKeyChecking", "no")
            setConfig("PreferredAuthentications", "none")
            setDaemonThread(true)
            setSocketFactory(sockets)
        }

    private fun <T> Session.run(
        command: String,
        what: String,
        read: (output: ByteArray?, errors: String) -> TabletAnswer<T>,
    ): TabletAnswer<T> {
        val errors = FirstBytes(MAX_ERROR_BYTES)
        val channel = openChannel("exec") as ChannelExec
        channel.setCommand(command)
        channel.setErrStream(errors)
        val stream = channel.inputStream
        channel.connect()
        val output = stream.readNBytes(maxBytes + 1)
        if (output.size > maxBytes) return TabletAnswer.Failed("The tablet sent more than Devi takes")
        // A lost connection closes it too, without an exit status.
        while (!channel.isClosed) Thread.sleep(POLL_INTERVAL_MS)
        return when (val status = channel.exitStatus) {
            NO_EXIT_STATUS -> TabletAnswer.Silent
            ANOTHER_TABLETS -> TabletAnswer.OtherTablet
            TOO_OLD -> TabletAnswer.Failed("This tablet's version is too old to $what")
            else -> read(output.takeIf { status == 0 }, errors.toString().trim())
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
 * Goes no further unless this is the Pi of the tablet [id].
 *
 * A tablet has another ID in each environment. registry.json has the one in production, and setup-done.json the one
 * with which it was last set up, which is that in dev once it has moved there. Either file can be missing. The ID is
 * one whole word of them, and the only other one is a longer secret. They belong to the kiosk's user, hence sudo.
 */
private fun onlyOn(id: String) =
    "sudo grep -qswF $id $STATE/registry.json $STATE/setup-done.json || exit $ANOTHER_TABLETS;"

/** Writes a picture of the screen, which belongs to the kiosk's user too, to standard output. */
private const val SCREENSHOT =
    "test -x /usr/local/sbin/kiosk-screenshot || exit $TOO_OLD; exec sudo /usr/local/sbin/kiosk-screenshot"

/**
 * Writes what the tablet's channel has to standard output, and then starts the service which Check for updates on its
 * screen does. That one looks for itself, so it's started whatever became of the first look, and is left to run. They
 * don't run at the same time, as the tablet can only look into one update at once.
 */
private const val CHECK_FOR_UPDATE =
    "test -x /usr/local/sbin/kiosk-update || exit $TOO_OLD; " +
        "sudo timeout 60 /usr/local/sbin/kiosk-update check; " +
        "exec sudo systemctl start --no-block kiosk-update.service"

private fun ByteArray.isPng() = size > PNG_SIGNATURE.size && PNG_SIGNATURE.contentEquals(copyOf(PNG_SIGNATURE.size))
