package org.vorkinn.devi.containers

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory

private const val USER = "devi-restart"
private val SIGN_IN_TIMEOUT = 10.seconds
private val POLL_INTERVAL = 100.milliseconds

/** What a channel's exit status is as long as the host hasn't sent one. */
private const val NO_EXIT_STATUS = -1

private val UNCONFIRMED =
    RestartResult.Refused("The host didn't confirm it, so check the container before trying again")

/**
 * Restarts containers on [host], as a user for which the host runs the same script whatever it's asked. The script
 * takes the whole command as the name of the container to restart, and exits with 0 once Docker has.
 *
 * @param timeout how long that may take. Docker gives a container ten seconds to stop, unless it asks for more.
 */
class ContainerRestarter(private val host: RestartHost, private val timeout: Duration = 60.seconds) {
    private val log = LoggerFactory.getLogger(ContainerRestarter::class.java)

    suspend fun restart(name: String): RestartResult {
        log.info("Restarting {} on {}", name, host.address)
        // JSch blocks while it signs in and sends.
        val result = withContext(Dispatchers.IO) { signedIn { session -> session.restart(name) } }
        if (result is RestartResult.Refused) log.warn("{} on {}: {}", name, host.address, result.reason)
        return result
    }

    private suspend fun signedIn(block: suspend (Session) -> RestartResult): RestartResult {
        val session =
            try {
                session().apply { connect(SIGN_IN_TIMEOUT.inWholeMilliseconds.toInt()) }
            } catch (e: JSchException) {
                log.error("Couldn't sign in to {}", host.address, e)
                return RestartResult.Refused("Couldn't sign in to the host, so nothing was restarted")
            }
        return try {
            withTimeoutOrNull(timeout) { block(session) } ?: UNCONFIRMED
        } catch (e: JSchException) {
            log.error("Lost {} while it was restarting a container", host.address, e)
            UNCONFIRMED
        } finally {
            session.disconnect()
        }
    }

    private fun session(): Session {
        val jsch = JSch()
        jsch.addIdentity(USER, host.privateKey, null, null)
        val (_, key) = host.hostKey.split(' ')
        // known_hosts only names the port if it isn't SSH's own.
        val name = if (host.port == SSH_PORT) host.address else "[${host.address}]:${host.port}"
        jsch.hostKeyRepository.add(HostKey(name, Base64.getDecoder().decode(key)), null)
        return jsch.getSession(USER, host.address, host.port).apply {
            setConfig("StrictHostKeyChecking", "yes")
            setConfig("PreferredAuthentications", "publickey")
            setDaemonThread(true)
        }
    }

    private suspend fun Session.restart(name: String): RestartResult {
        val errors = ByteArrayOutputStream()
        val channel = openChannel("exec") as ChannelExec
        channel.setCommand(name)
        channel.setErrStream(errors)
        channel.connect()
        // A lost connection closes it too, without an exit status.
        while (!channel.isClosed) delay(POLL_INTERVAL)
        return when (channel.exitStatus) {
            0 -> RestartResult.Restarted
            NO_EXIT_STATUS -> UNCONFIRMED
            else ->
                RestartResult.Refused(
                    errors.toString(Charsets.UTF_8).trim().ifEmpty {
                        "The host couldn't restart it, and didn't say why"
                    }
                )
        }
    }
}
