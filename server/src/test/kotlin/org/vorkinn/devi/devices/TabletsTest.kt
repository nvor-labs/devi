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
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostKind
import org.vorkinn.devi.hosts.TAILNET
import org.vorkinn.devi.hosts.host

private val NOT_FOUND =
    ScreenshotResult.Refused("Couldn't reach this tablet. It may be offline, or not let Devi in over Tailscale")

class TabletsTest {

    private val png = byteArrayOf(1, 2, 3)
    private var pis = listOf(pi("max-1"), pi("max-2"), pi("max-3"))
    private val asked = mutableListOf<String>()
    private val answers = mutableMapOf<String, suspend () -> TabletAnswer<ByteArray>>()
    private val updates = mutableMapOf<String, suspend () -> TabletAnswer<UpdateResult>>()

    private val tablets =
        Tablets(
            hosts = { pis },
            takeScreenshot = { address, id ->
                assertEquals(KITCHEN, id)
                val name = address.removeSuffix(".$TAILNET")
                asked += name
                answers[name]?.invoke() ?: TabletAnswer.OtherTablet
            },
            startUpdate = { address, id ->
                assertEquals(KITCHEN, id)
                val name = address.removeSuffix(".$TAILNET")
                asked += name
                updates[name]?.invoke() ?: TabletAnswer.OtherTablet
            },
        )

    /** Tablets which can't be found, as [hosts] doesn't say where to ask. */
    private fun tabletsWith(hosts: suspend () -> List<Host>) =
        Tablets(hosts, takeScreenshot = { _, _ -> error("asked") }, startUpdate = { _, _ -> error("asked") })

    private fun pi(name: String, lastSeen: Instant? = null) =
        host(name, user = "admin", kind = HostKind.PI, lastSeen = lastSeen)

    private suspend fun askedFor(): Pair<ScreenshotResult, List<String>> {
        asked.clear()
        val result = tablets.screenshot(KITCHEN)
        return result to asked.sorted()
    }

    private fun assertTaken(result: ScreenshotResult) = assertSame(png, assertIs<ScreenshotResult.Taken>(result).png)

    @Test
    fun `finds the tablet among the Pis which are online`() = runTest {
        pis = pis + host("nikolai-server") + pi("max-4", lastSeen = Instant.parse("2026-01-02T03:04:05Z"))
        answers["max-2"] = {
            delay(1.seconds)
            TabletAnswer.Given(png)
        }

        val (result, asked) = askedFor()

        assertTaken(result)
        assertEquals(listOf("max-1", "max-2", "max-3"), asked)
    }

    @Test
    fun `doesn't wait for the others`() = runTest {
        answers["max-1"] = { awaitCancellation() }
        answers["max-2"] = { TabletAnswer.Given(png) }

        assertTaken(tablets.screenshot(KITCHEN))
        assertEquals(0, currentTime)
    }

    @Test
    fun `asks only the right one the next time`() = runTest {
        answers["max-2"] = { TabletAnswer.Given(png) }
        askedFor()

        val (result, asked) = askedFor()

        assertTaken(result)
        assertEquals(listOf("max-2"), asked)
    }

    @Test
    fun `finds a tablet which has moved to another Pi`() = runTest {
        answers["max-2"] = { TabletAnswer.Given(png) }
        askedFor()
        answers.clear()
        answers["max-3"] = { TabletAnswer.Given(png) }

        val (result, asked) = askedFor()

        assertTaken(result)
        assertEquals(listOf("max-1", "max-2", "max-3"), asked)
    }

    @Test
    fun `says that a tablet it knows didn't answer, and looks for it anew the next time`() = runTest {
        answers["max-2"] = { TabletAnswer.Given(png) }
        askedFor()
        answers["max-2"] = { TabletAnswer.Silent }

        assertEquals(ScreenshotResult.Refused("The tablet didn't answer") to listOf("max-2"), askedFor())
        assertEquals(NOT_FOUND to listOf("max-1", "max-2", "max-3"), askedFor())
    }

    @Test
    fun `says that a tablet it knows didn't answer when it takes too long`() = runTest {
        answers["max-2"] = { TabletAnswer.Given(png) }
        askedFor()
        answers["max-2"] = { awaitCancellation() }

        assertEquals(ScreenshotResult.Refused("The tablet didn't answer"), tablets.screenshot(KITCHEN))
        assertEquals(20_000, currentTime)
    }

    @Test
    fun `says so when Tailscale takes too long`() = runTest {
        val result = tabletsWith { awaitCancellation() }.screenshot(KITCHEN)

        assertEquals(ScreenshotResult.Refused("Couldn't ask Tailscale where the tablet is"), result)
    }

    @Test
    fun `passes on why the tablet couldn't`() = runTest {
        answers["max-1"] = { TabletAnswer.Silent }
        answers["max-3"] = { TabletAnswer.Failed("Its screen may be asleep") }

        assertEquals(ScreenshotResult.Refused("Its screen may be asleep"), tablets.screenshot(KITCHEN))
    }

    @Test
    fun `says so when no Pi is this tablet's, or none is online`() = runTest {
        assertEquals(NOT_FOUND, tablets.screenshot(KITCHEN))

        pis = emptyList()
        assertEquals(NOT_FOUND, tablets.screenshot(KITCHEN))
    }

    @Test
    fun `gives up after 20 seconds`() = runTest {
        answers["max-1"] = { awaitCancellation() }

        assertEquals(NOT_FOUND, tablets.screenshot(KITCHEN))
        assertEquals(20_000, currentTime)
    }

    @Test
    fun `says so when Tailscale doesn't tell which Pis there are`() = runTest {
        val result = tabletsWith { error("Tailscale answered with 500") }

        assertEquals(
            ScreenshotResult.Refused("Couldn't ask Tailscale where the tablet is"),
            result.screenshot(KITCHEN),
        )
    }

    @Test
    fun `has the tablet check for an update, wherever a screenshot found it`() = runTest {
        answers["max-2"] = { TabletAnswer.Given(png) }
        askedFor()
        asked.clear()
        updates["max-2"] = { TabletAnswer.Given(UpdateResult.Installing("v2.139.0")) }

        assertEquals(UpdateResult.Installing("v2.139.0"), tablets.checkForUpdate(KITCHEN))
        assertEquals(listOf("max-2"), asked)
    }

    @Test
    fun `passes on why the tablet couldn't check for an update`() = runTest {
        updates["max-3"] = { TabletAnswer.Failed("The tablet couldn't start the check") }

        assertEquals(
            UpdateResult.Refused("The tablet couldn't start the check"),
            tablets.checkForUpdate(KITCHEN),
        )
    }

    @Test
    fun `gives a check for an update 80 seconds`() = runTest {
        updates["max-1"] = { awaitCancellation() }

        assertEquals(UpdateResult.Refused(NOT_FOUND.reason), tablets.checkForUpdate(KITCHEN))
        assertEquals(80_000, currentTime)
    }
}
