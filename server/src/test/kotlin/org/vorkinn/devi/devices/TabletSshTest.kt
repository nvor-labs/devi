package org.vorkinn.devi.devices

import java.net.ServerSocket
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class TabletSshTest {

    @BeforeTest
    fun reset() {
        TestTablet.letsDeviIn(true)
        TestTablet.isRegistered(production = true)
        TestTablet.screenshotsAre()
    }

    private fun screenshot(
        id: String = KITCHEN,
        port: Int = TestTablet.port,
        timeout: Duration = 15.seconds,
        maxBytes: Int = 4_000_000,
    ) = runBlocking {
        withTimeout(20.seconds) { TabletSsh(port, timeout, maxBytes).screenshot(TestTablet.address, id) }
    }

    @Test
    fun `gets the picture as the tablet took it, without a key`() {
        val answer = assertIs<TabletAnswer.Picture>(screenshot())

        assertContentEquals(TestTablet.picture(), answer.png)
    }

    @Test
    fun `knows the tablet by its ID in the dev environment too`() {
        assertIs<TabletAnswer.Picture>(screenshot(KITCHEN_ON_DEV))

        TestTablet.isRegistered(production = false)
        assertIs<TabletAnswer.Picture>(screenshot(KITCHEN_ON_DEV))
        assertEquals(TabletAnswer.OtherTablet, screenshot(KITCHEN))
    }

    @Test fun `gets no picture from another tablet`() = assertEquals(TabletAnswer.OtherTablet, screenshot(HALL))

    @Test
    fun `doesn't take a part of the ID, or the tablet's secret, for the ID`() {
        assertEquals(TabletAnswer.OtherTablet, screenshot(KITCHEN.dropLast(1)))
        assertEquals(TabletAnswer.OtherTablet, screenshot("0123456789ab"))
    }

    @Test
    fun `never runs what isn't an ID`() {
        assertEquals(TabletAnswer.OtherTablet, screenshot("$KITCHEN; reboot"))
        assertEquals(TabletAnswer.OtherTablet, screenshot(""))
        // Nobody is asked, or this would be Silent.
        assertEquals(TabletAnswer.OtherTablet, screenshot("$KITCHEN; reboot", port = closedPort()))
    }

    @Test
    fun `says so when the tablet is too old`() {
        TestTablet.hasNoScreenshots()

        assertEquals(TabletAnswer.Failed("This tablet's version is too old to take screenshots"), screenshot())
    }

    @Test
    fun `says so when the tablet can't take one`() {
        TestTablet.screenshotsAre("echo 'no wl_output' >&2; exit 1")

        assertEquals(COULD_NOT, screenshot())
    }

    @Test
    fun `refuses what isn't a picture`() {
        TestTablet.screenshotsAre("echo hello")
        assertEquals(COULD_NOT, screenshot())

        TestTablet.screenshotsAre("exit 0")
        assertEquals(COULD_NOT, screenshot())
    }

    @Test
    fun `refuses a picture which is too large`() =
        assertEquals(TabletAnswer.Failed("The tablet's screenshot is too large"), screenshot(maxBytes = 1_000_000))

    @Test
    fun `gives up on a tablet which takes too long`() {
        TestTablet.screenshotsAre("sleep 60")

        assertEquals(TabletAnswer.Silent, screenshot(timeout = 2.seconds))
    }

    @Test
    fun `doesn't wait for a Pi which says nothing once nobody wants its answer`() {
        // It takes connections, but never says anything.
        ServerSocket(0).use { mute ->
            val took = measureTime {
                assertEquals(TabletAnswer.Silent, screenshot(port = mute.localPort, timeout = 300.milliseconds))
            }

            assertTrue(took < 2.seconds, "It took $took")
        }
    }

    @Test
    fun `survives a tablet which never stops complaining`() {
        TestTablet.screenshotsAre("head -c 3000000 /dev/zero | tr '\\0' x >&2; exit 1")

        assertEquals(COULD_NOT, screenshot())
    }

    @Test
    fun `reports a connection lost on the way`() {
        TestTablet.screenshotsAre("printf '\\211PNG'; pkill -f 'sshd.*admin'")

        assertEquals(TabletAnswer.Silent, screenshot())
    }

    @Test
    fun `reports a tablet which doesn't let Devi in`() {
        TestTablet.letsDeviIn(false)

        assertEquals(TabletAnswer.Silent, screenshot())
    }

    @Test
    fun `reports a tablet which can't be reached`() = assertEquals(TabletAnswer.Silent, screenshot(port = closedPort()))

    private fun closedPort() = ServerSocket(0).use { it.localPort }

    private companion object {
        val COULD_NOT = TabletAnswer.Failed("The tablet couldn't take a screenshot. Its screen may be asleep")
    }
}
