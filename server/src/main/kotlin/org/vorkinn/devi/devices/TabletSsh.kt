package org.vorkinn.devi.devices

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory

private const val SSH_PORT = 22

/** The tablets' account for maintenance, which may do everything as root. */
private const val USER = "admin"
private val SIGN_IN_TIMEOUT = 5.seconds
private const val POLL_INTERVAL_MS = 20L
private const val MAX_BYTES = 20_000_000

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
        val session = session(address)
        return try {
            // JSch blocks while it signs in and receives.
            withTimeoutOrNull(timeout) {
                runInterruptible(Dispatchers.IO) {
                    session.connect(SIGN_IN_TIMEOUT.inWholeMilliseconds.toInt())
                    session.screenshot(id)
                }
            } ?: TabletAnswer.Silent
        } catch (e: JSchException) {
            log.warn("Couldn't ask {} for a screenshot: {}", address, e.message)
            TabletAnswer.Silent
        } catch (e: IOException) {
            log.warn("Lost {} while it sent a screenshot: {}", address, e.message)
            TabletAnswer.Silent
        } finally {
            session.disconnect()
        }
    }

    private fun session(address: String): Session =
        JSch().getSession(USER, address, port).apply {
            setConfig("StrictHostKeyChecking", "no")
            setConfig("PreferredAuthentications", "none")
            setDaemonThread(true)
        }

    private fun Session.screenshot(id: String): TabletAnswer {
        val errors = ByteArrayOutputStream()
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
                log.warn("{} took no screenshot: {}", host, errors.toString(Charsets.UTF_8).trim())
                TabletAnswer.Failed("The tablet couldn't take a screenshot. Its screen may be asleep")
            }
        }
    }
}

/**
 * Writes a picture of the screen to standard output, if this is the Pi of the tablet [id]. The ID is one whole word of
 * the file, whose other one is a longer secret. The file and the screen belong to the kiosk's user, hence sudo.
 */
private fun command(id: String) =
    "sudo grep -qwF $id /home/kiosk/.local/state/the-max-mix/registry.json || exit $ANOTHER_TABLETS; " +
        "test -x /usr/local/sbin/kiosk-screenshot || exit $TOO_OLD; " +
        "exec sudo /usr/local/sbin/kiosk-screenshot"

private fun ByteArray.isPng() =
    size > PNG_SIGNATURE.size && PNG_SIGNATURE.contentEquals(copyOf(PNG_SIGNATURE.size))
