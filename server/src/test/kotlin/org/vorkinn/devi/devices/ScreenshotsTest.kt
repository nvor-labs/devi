@file:OptIn(ExperimentalCoroutinesApi::class)

package org.vorkinn.devi.devices

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.vorkinn.devi.hosts.HostKind
import org.vorkinn.devi.hosts.TAILNET
import org.vorkinn.devi.hosts.host

private val NOT_FOUND =
    ScreenshotResult.Refused("Couldn't reach this tablet. It may be offline, or not let Devi in over Tailscale")

class ScreenshotsTest {

    private val png = byteArrayOf(1, 2, 3)
    private var pis = listOf(pi("max-1"), pi("max-2"), pi("max-3"))
    private val asked = mutableListOf<String>()
    private val answers = mutableMapOf<String, suspend () -> TabletAnswer>()

    private val screenshots =
        Screenshots(
            hosts = { pis },
            ask = { address, id ->
                assertEquals(KITCHEN, id)
                val name = address.removeSuffix(".$TAILNET")
                asked += name
                answers[name]?.invoke() ?: TabletAnswer.OtherTablet
            },
        )

    private fun pi(name: String, lastSeen: Instant? = null) =
        host(name, user = "admin", kind = HostKind.PI, lastSeen = lastSeen)

    private suspend fun askedFor(): Pair<ScreenshotResult, List<String>> {
        asked.clear()
        val result = screenshots.take(KITCHEN)
        return result to asked.sorted()
    }

    private fun assertTaken(result: ScreenshotResult) = assertSame(png, assertIs<ScreenshotResult.Taken>(result).png)

    @Test
    fun `finds the tablet among the Pis which are online`() = runTest {
        pis = pis + host("nikolai-server") + pi("max-4", lastSeen = Instant.parse("2026-01-02T03:04:05Z"))
        answers["max-2"] = {
            delay(1.seconds)
            TabletAnswer.Picture(png)
        }

        val (result, asked) = askedFor()

        assertTaken(result)
        assertEquals(listOf("max-1", "max-2", "max-3"), asked)
    }

    @Test
    fun `doesn't wait for the others`() = runTest {
        answers["max-1"] = { awaitCancellation() }
        answers["max-2"] = { TabletAnswer.Picture(png) }

        assertTaken(screenshots.take(KITCHEN))
        assertEquals(0, currentTime)
    }

    @Test
    fun `asks only the right one the next time`() = runTest {
        answers["max-2"] = { TabletAnswer.Picture(png) }
        askedFor()

        val (result, asked) = askedFor()

        assertTaken(result)
        assertEquals(listOf("max-2"), asked)
    }

    @Test
    fun `finds a tablet which has moved to another Pi`() = runTest {
        answers["max-2"] = { TabletAnswer.Picture(png) }
        askedFor()
        answers.clear()
        answers["max-3"] = { TabletAnswer.Picture(png) }

        val (result, asked) = askedFor()

        assertTaken(result)
        assertEquals(listOf("max-1", "max-2", "max-3"), asked)
    }

    @Test
    fun `says that a tablet it knows didn't answer, and looks for it anew the next time`() = runTest {
        answers["max-2"] = { TabletAnswer.Picture(png) }
        askedFor()
        answers["max-2"] = { TabletAnswer.Silent }

        assertEquals(ScreenshotResult.Refused("The tablet didn't answer") to listOf("max-2"), askedFor())
        assertEquals(NOT_FOUND to listOf("max-1", "max-2", "max-3"), askedFor())
    }

    @Test
    fun `says that a tablet it knows didn't answer when it takes too long`() = runTest {
        answers["max-2"] = { TabletAnswer.Picture(png) }
        askedFor()
        answers["max-2"] = { awaitCancellation() }

        assertEquals(ScreenshotResult.Refused("The tablet didn't answer"), screenshots.take(KITCHEN))
        assertEquals(20_000, currentTime)
    }

    @Test
    fun `says so when Tailscale takes too long`() = runTest {
        val result = Screenshots(hosts = { awaitCancellation() }, ask = { _, _ -> error("asked") }).take(KITCHEN)

        assertEquals(ScreenshotResult.Refused("Couldn't ask Tailscale where the tablet is"), result)
    }

    @Test
    fun `passes on why the tablet couldn't`() = runTest {
        answers["max-1"] = { TabletAnswer.Silent }
        answers["max-3"] = { TabletAnswer.Failed("Its screen may be asleep") }

        assertEquals(ScreenshotResult.Refused("Its screen may be asleep"), screenshots.take(KITCHEN))
    }

    @Test
    fun `says so when no Pi is this tablet's, or none is online`() = runTest {
        assertEquals(NOT_FOUND, screenshots.take(KITCHEN))

        pis = emptyList()
        assertEquals(NOT_FOUND, screenshots.take(KITCHEN))
    }

    @Test
    fun `gives up after 20 seconds`() = runTest {
        answers["max-1"] = { awaitCancellation() }

        assertEquals(NOT_FOUND, screenshots.take(KITCHEN))
        assertEquals(20_000, currentTime)
    }

    @Test
    fun `says so when Tailscale doesn't tell which Pis there are`() = runTest {
        val result = Screenshots(hosts = { error("Tailscale answered with 500") }, ask = { _, _ -> error("asked") })

        assertEquals(
            ScreenshotResult.Refused("Couldn't ask Tailscale where the tablet is"),
            result.take(KITCHEN),
        )
    }
}
