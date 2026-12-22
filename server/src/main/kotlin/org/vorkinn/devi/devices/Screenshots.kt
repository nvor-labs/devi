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

private val NOT_FOUND =
    ScreenshotResult.Refused("Couldn't reach this tablet. It may be offline, or not let Devi in over Tailscale")

/**
 * Takes screenshots of the tablets. Nothing says which machine on the tailnet a tablet is, so this asks all the Pis
 * which are online, and remembers which one it was.
 *
 * @param hosts the machines on the tailnet
 * @param ask asks the Pi at an address for a picture, if it's the one of the tablet with an ID
 */
class Screenshots(
    private val hosts: suspend () -> List<Host>,
    private val ask: suspend (address: String, id: String) -> TabletAnswer,
    private val timeout: Duration = 20.seconds,
) {
    private val log = LoggerFactory.getLogger(Screenshots::class.java)

    /** The address each tablet last answered on, by its ID. */
    private val addresses = ConcurrentHashMap<String, String>()

    suspend fun take(id: String): ScreenshotResult {
        log.info("Taking a screenshot of {}", id)
        // What it means if the time runs out.
        var tooLate = COULD_NOT_ASK_TAILSCALE
        return withTimeoutOrNull(timeout) {
            val pis = pisOrNull() ?: return@withTimeoutOrNull COULD_NOT_ASK_TAILSCALE
            // If it doesn't answer, the next time asks them all.
            val known = addresses.remove(id)?.takeIf { it in pis }
            if (known != null) {
                tooLate = DID_NOT_ANSWER
                val answer = askOne(known, id)
                if (answer != TabletAnswer.OtherTablet) return@withTimeoutOrNull answer.toResult(DID_NOT_ANSWER)
            }
            tooLate = NOT_FOUND
            askAll(pis - setOfNotNull(known), id).toResult(NOT_FOUND)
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
    private suspend fun askAll(pis: List<String>, id: String): TabletAnswer? = channelFlow {
        pis.forEach { launch { send(askOne(it, id)) } }
    }
        .firstOrNull { it.isFromTheTablet() }

    private suspend fun askOne(address: String, id: String): TabletAnswer =
        ask(address, id).also { if (it.isFromTheTablet()) addresses[id] = address }

    private fun TabletAnswer.isFromTheTablet() = this is TabletAnswer.Picture || this is TabletAnswer.Failed

    private fun TabletAnswer?.toResult(otherwise: ScreenshotResult) =
        when (this) {
            is TabletAnswer.Picture -> ScreenshotResult.Taken(png)
            is TabletAnswer.Failed -> ScreenshotResult.Refused(reason)
            else -> otherwise
        }

    private companion object {
        val DID_NOT_ANSWER = ScreenshotResult.Refused("The tablet didn't answer")
        val COULD_NOT_ASK_TAILSCALE = ScreenshotResult.Refused("Couldn't ask Tailscale where the tablet is")
    }
}
