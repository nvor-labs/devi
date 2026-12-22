package org.vorkinn.devi.devices

import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostKind

/**
 * Reaches the tablets. Nothing says which machine on the tailnet a tablet is, so this asks all the Pis which are
 * online, and remembers which one it was.
 *
 * @param hosts the machines on the tailnet
 * @param takeScreenshot asks the Pi at an address for a picture, if it's the one of the tablet with an ID
 * @param startUpdate has the Pi at an address check for an update, if it's the one of the tablet with an ID
 */
class Tablets(
    private val hosts: suspend () -> List<Host>,
    private val takeScreenshot: suspend (address: String, id: String) -> TabletAnswer<ByteArray>,
    private val startUpdate: suspend (address: String, id: String) -> TabletAnswer<UpdateResult>,
) {
    private val log = LoggerFactory.getLogger(Tablets::class.java)

    /** The address each tablet last answered on, by its ID. */
    private val addresses = ConcurrentHashMap<String, String>()

    suspend fun screenshot(id: String): ScreenshotResult {
        log.info("Taking a screenshot of {}", id)
        return when (val answer = answerOf(id, SCREENSHOT_TIMEOUT, takeScreenshot)) {
            is TabletAnswer.Given -> ScreenshotResult.Taken(answer.value)
            is TabletAnswer.Failed -> ScreenshotResult.Refused(answer.reason)
        }
    }

    suspend fun checkForUpdate(id: String): UpdateResult {
        log.info("Having {} check for an update", id)
        return when (val answer = answerOf(id, UPDATE_TIMEOUT, startUpdate)) {
            is TabletAnswer.Given -> answer.value
            is TabletAnswer.Failed -> UpdateResult.Refused(answer.reason)
        }
    }

    /** What the tablet [id] answers to [ask], or why it can't be asked. */
    private suspend fun <T> answerOf(
        id: String,
        timeout: Duration,
        ask: suspend (address: String, id: String) -> TabletAnswer<T>,
    ): TabletAnswer.FromTheTablet<T> {
        // What it means if the time runs out.
        var tooLate = COULD_NOT_ASK_TAILSCALE
        return withTimeoutOrNull(timeout) {
            val pis = pisOrNull() ?: return@withTimeoutOrNull COULD_NOT_ASK_TAILSCALE
            // If it doesn't answer, the next time asks them all.
            val known = addresses.remove(id)?.takeIf { it in pis }
            if (known != null) {
                tooLate = DID_NOT_ANSWER
                when (val answer = ask(known, id)) {
                    is TabletAnswer.FromTheTablet -> return@withTimeoutOrNull answer.also { addresses[id] = known }
                    TabletAnswer.Silent -> return@withTimeoutOrNull DID_NOT_ANSWER
                    TabletAnswer.OtherTablet -> {}
                }
            }
            tooLate = NOT_FOUND
            firstAnswer(pis - setOfNotNull(known), id, ask) ?: NOT_FOUND
        } ?: tooLate
    }

    /** The addresses of the Pis which are online, or null if Tailscale doesn't say. */
    @Suppress("TooGenericExceptionCaught") // Whatever fails, the user has to be told.
    private suspend fun pisOrNull(): List<String>? =
        try {
            hosts().filter { it.kind == HostKind.PI && it.online }.map { it.address }
        } catch (e: Exception) {
            // A lost connection can look like a cancellation, so only stop if it's this coroutine that was cancelled.
            currentCoroutineContext().ensureActive()
            log.error("Couldn't fetch the hosts", e)
            null
        }

    /** The answer of the tablet's Pi, as soon as it's there, or null if it isn't one of [pis]. */
    private suspend fun <T> firstAnswer(
        pis: List<String>,
        id: String,
        ask: suspend (address: String, id: String) -> TabletAnswer<T>,
    ): TabletAnswer.FromTheTablet<T>? = channelFlow {
        pis.forEach { address ->
            launch {
                val answer = ask(address, id)
                if (answer is TabletAnswer.FromTheTablet) {
                    addresses[id] = address
                    send(answer)
                }
            }
        }
    }
        .firstOrNull()

    private companion object {
        val SCREENSHOT_TIMEOUT = 20.seconds

        /** Longer than [TabletSsh] waits for the tablet, which can have to be found first. */
        val UPDATE_TIMEOUT = 80.seconds
        val NOT_FOUND =
            TabletAnswer.Failed("Couldn't reach this tablet. It may be offline, or not let Devi in over Tailscale")
        val DID_NOT_ANSWER = TabletAnswer.Failed("The tablet didn't answer")
        val COULD_NOT_ASK_TAILSCALE = TabletAnswer.Failed("Couldn't ask Tailscale where the tablet is")
    }
}
