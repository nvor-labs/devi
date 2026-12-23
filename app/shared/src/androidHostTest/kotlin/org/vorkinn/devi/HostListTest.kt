package org.vorkinn.devi

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostKind

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class HostListTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val britishTime = BritishTime()

    private val server = host("nikolai-server")
    private val pi = host("the-max-mix-2", kind = HostKind.PI)

    @Test
    fun `lists the servers and then the Pis, by name, with those that are offline last`() {
        show(
            listOf(
                pi,
                host("the-max-mix-1", kind = HostKind.PI, online = false),
                server,
                host("countdown-prod", user = "ubuntu"),
            )
        )

        assertInOrder("Servers", "countdown-prod", "nikolai-server", "Pis", "the-max-mix-2", "the-max-mix-1")
    }

    @Test
    fun `shows only the kinds there are`() {
        show(listOf(pi))

        compose.onNodeWithText("Pis").assertIsDisplayed()
        compose.onNodeWithText("Servers").assertDoesNotExist()
    }

    @Test
    fun `says which account it signs in to, and whether the host is online`() {
        show(listOf(pi))

        card("the-max-mix-2").assert(hasText("nikolai@the-max-mix-2")).assert(hasContentDescription("Online"))
    }

    @Test
    fun `says when an offline host was last seen`() {
        show(listOf(pi.copy(online = false, lastSeen = START - 1.hours)))

        card("the-max-mix-2")
            .assert(hasText("nikolai@the-max-mix-2 · Last seen 14:04"))
            .assert(hasContentDescription("Offline"))
    }

    @Test
    fun `a host reaches from one edge of the screen to the other`() {
        show(listOf(server))

        val row = card("nikolai-server").getBoundsInRoot()

        assertEquals(0.dp, row.left)
        assertEquals(compose.onRoot().getBoundsInRoot().right, row.right)
    }

    @Test
    fun `tapping a host opens it in the SSH app`() {
        show(listOf(server, pi))

        card("the-max-mix-2").performClick()

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("ssh://nikolai@the-max-mix-2.tail1234.ts.net", intent.dataString)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test
    fun `an offline host can be tapped too, as Tailscale may be behind`() {
        show(listOf(pi.copy(online = false)))

        card("the-max-mix-2").performClick()

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("ssh://nikolai@the-max-mix-2.tail1234.ts.net", intent.dataString)
    }

    @Test
    fun `says so if there is no SSH app`() {
        // Has starting an activity fail when no app has it, as it does on a phone.
        shadowOf(compose.activity.application).checkActivities(true)
        show(listOf(server))

        card("nikolai-server").performClick()

        compose
            .onNodeWithText("No app on this device opens SSH links. ConnectBot is one that does.")
            .assertIsDisplayed()
    }

    @Test
    fun `a Pi's screen button opens its screen in the VNC app`() {
        show(listOf(server, pi))

        compose.onNodeWithContentDescription("Screen of the-max-mix-2").performClick()

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("vnc://the-max-mix-2.tail1234.ts.net:5900", intent.dataString)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test
    fun `only a Pi has a screen button`() {
        show(listOf(server, pi))

        compose.onNodeWithContentDescription("Screen of the-max-mix-2").assertIsDisplayed()
        compose.onNodeWithContentDescription("Screen of nikolai-server").assertDoesNotExist()
    }

    @Test
    fun `an offline Pi has a screen button too, as Tailscale may be behind`() {
        show(listOf(pi.copy(online = false)))

        compose.onNodeWithContentDescription("Screen of the-max-mix-2").performClick()

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("vnc://the-max-mix-2.tail1234.ts.net:5900", intent.dataString)
    }

    @Test
    fun `says so if there is no VNC app`() {
        shadowOf(compose.activity.application).checkActivities(true)
        show(listOf(pi))

        compose.onNodeWithContentDescription("Screen of the-max-mix-2").performClick()

        compose.onNodeWithText("No app on this device opens VNC links. bVNC is one that does.").assertIsDisplayed()
    }

    @Test
    fun `has Tailscale connect before opening the VNC app`() {
        val phone = TailscalePhone()
        show(listOf(pi))

        compose.onNodeWithContentDescription("Screen of the-max-mix-2").performClick()

        compose.onNodeWithText("Connecting to the tailnet…").assertIsDisplayed()
        assertEquals(listOf("com.tailscale.ipn"), phone.askedToConnect())
        assertNull(shadowOf(compose.activity).nextStartedActivity)

        phone.connect(vpn = true, address = "100.101.102.103")
        compose.mainClock.advanceTimeBy(1_000)

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("vnc://the-max-mix-2.tail1234.ts.net:5900", intent.dataString)
    }

    @Test
    fun `opens only what was tapped last, the host or its screen, while Tailscale connects`() {
        val phone = TailscalePhone()
        show(listOf(pi))

        card("the-max-mix-2").performClick()
        compose.onNodeWithContentDescription("Screen of the-max-mix-2").performClick()
        phone.connect(vpn = true, address = "100.101.102.103")
        compose.mainClock.advanceTimeBy(1_000)

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("vnc://the-max-mix-2.tail1234.ts.net:5900", intent.dataString)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test
    fun `has Tailscale connect before opening the SSH app`() {
        val phone = TailscalePhone()
        show(listOf(server))

        card("nikolai-server").performClick()

        compose.onNodeWithText("Connecting to the tailnet…").assertIsDisplayed()
        assertEquals(listOf("com.tailscale.ipn"), phone.askedToConnect())
        assertNull(shadowOf(compose.activity).nextStartedActivity)

        phone.connect(vpn = true, address = "100.101.102.103")
        compose.mainClock.advanceTimeBy(1_000)

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("ssh://nikolai@nikolai-server.tail1234.ts.net", intent.dataString)
        compose.onNodeWithText("Connecting to the tailnet…").assertDoesNotExist()
    }

    @Test
    fun `leaves Tailscale alone when the phone is on the tailnet`() {
        val phone = TailscalePhone()
        phone.connect(vpn = true, address = "100.101.102.103")
        show(listOf(server))

        card("nikolai-server").performClick()

        assertEquals(emptyList(), phone.askedToConnect())
        compose.onNodeWithText("Connecting to the tailnet…").assertDoesNotExist()
        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("ssh://nikolai@nikolai-server.tail1234.ts.net", intent.dataString)
    }

    @Test
    fun `has Tailscale connect when another VPN is on`() {
        val phone = TailscalePhone()
        phone.connect(vpn = true, address = "10.8.0.2")
        show(listOf(server))

        card("nikolai-server").performClick()

        compose.onNodeWithText("Connecting to the tailnet…").assertIsDisplayed()
        assertEquals(listOf("com.tailscale.ipn"), phone.askedToConnect())
    }

    @Test
    fun `has Tailscale connect when the mobile network gives out addresses like Tailscale's`() {
        val phone = TailscalePhone()
        phone.connect(vpn = false, address = "100.101.102.103")
        show(listOf(server))

        card("nikolai-server").performClick()

        compose.onNodeWithText("Connecting to the tailnet…").assertIsDisplayed()
        assertEquals(listOf("com.tailscale.ipn"), phone.askedToConnect())
    }

    @Test
    fun `opens the SSH app anyway if Tailscale takes too long`() {
        TailscalePhone()
        show(listOf(server))

        card("nikolai-server").performClick()
        compose.mainClock.advanceTimeBy(8_000)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
        compose.mainClock.advanceTimeBy(3_000)

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("ssh://nikolai@nikolai-server.tail1234.ts.net", intent.dataString)
    }

    @Test
    fun `opens only the last host tapped while Tailscale connects`() {
        val phone = TailscalePhone()
        show(listOf(server, pi))

        card("nikolai-server").performClick()
        card("the-max-mix-2").performClick()
        compose.onNodeWithText("Connecting to the tailnet…").assertIsDisplayed()
        phone.connect(vpn = true, address = "100.101.102.103")
        compose.mainClock.advanceTimeBy(1_000)

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertEquals("ssh://nikolai@the-max-mix-2.tail1234.ts.net", intent.dataString)
        assertNull(shadowOf(compose.activity).nextStartedActivity)
    }

    @Test
    fun `says that there are no hosts`() {
        show(emptyList())

        compose.onNodeWithText("No hosts here yet").assertIsDisplayed()
    }

    @Test
    fun `shows that it is loading until the first list arrives`() {
        show(null)

        compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
        compose.onNodeWithText("No hosts here yet").assertDoesNotExist()
    }

    private fun show(hosts: List<Host>?) {
        val clock = compose.mainClock.testClock()
        compose.setContent { HostList(hosts, clock = clock) }
    }

    private fun card(name: String) = compose.onNodeWithText(name)

    /** Checks that [texts] show from the top down. */
    private fun assertInOrder(vararg texts: String) {
        val tops = texts.map { compose.onNodeWithText(it).getBoundsInRoot().top }

        assertTrue(tops == tops.sorted() && tops.toSet().size == tops.size, "The tops, in order: $tops")
    }
}
