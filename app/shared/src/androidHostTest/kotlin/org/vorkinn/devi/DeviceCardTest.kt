package org.vorkinn.devi

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.DeviceScreen
import org.vorkinn.devi.devices.DeviceStatus
import org.vorkinn.devi.devices.DeviceTailscale

private val GREEN = Color(0xFF2DA44E)
private val AMBER = Color(0xFFD4A72C)
private val RED = Color(0xFFCF222E)
private val GREY = Color(0xFF8C959F)

// Native graphics draw for real, which the colours depend on.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class DeviceCardTest {

    @get:Rule val compose = createComposeRule()
    @get:Rule val britishTime = BritishTime()

    @Test
    fun `shows the name, the version and the report's age`() {
        show(tablet("Kitchen", age = 3.minutes))

        card("Kitchen").assert(hasText("1.42.0 · 3 min ago"))
    }

    @Test
    fun `goes by its ID without a name`() {
        show(tablet(name = null, id = "0f1e2d3c4b5a"))

        compose.onNodeWithText("0f1e2d3c4b5a").assertIsDisplayed()
    }

    @Test
    fun `says how old a report is in the largest unit that fits`() {
        val ages =
            mapOf(
                // A phone whose clock is behind the server's.
                "future" to (-5).minutes,
                "seconds" to 59.seconds,
                "minute" to 1.minutes,
                "hour" to 119.minutes,
                "day" to 47.hours,
            )
        show(*ages.map { (name, age) -> tablet(name, id = name, age = age) }.toTypedArray())

        card("future").assert(hasText("1.42.0 · just now"))
        card("seconds").assert(hasText("1.42.0 · just now"))
        card("minute").assert(hasText("1.42.0 · 1 min ago"))
        card("hour").assert(hasText("1.42.0 · 1 h ago"))
        card("day").assert(hasText("1.42.0 · 1 d ago"))
    }

    @Test
    fun `is online with a green dot until its report is 20 minutes old`() {
        show(tablet(age = 19.minutes + 59.seconds))

        assertDot("Online", GREEN)
        card("Kitchen").assert(!hasText("Last seen", substring = true))
    }

    @Test
    fun `was last seen at a time, with a grey dot, once its report is 20 minutes old`() {
        show(tablet(age = 20.minutes))

        assertDot("Offline", GREY)
        card("Kitchen").assert(hasText("Last seen 14:44"))
    }

    @Test
    fun `has the date it was last seen once that is a day ago`() {
        show(tablet(age = 2.days))

        card("Kitchen").assert(hasText("Last seen 31 Dec 2025, 15:04"))
    }

    @Test
    fun `goes from online to last seen by itself, and ages`() {
        show(tablet(age = 18.minutes))
        card("Kitchen").assert(hasText("1.42.0 · 18 min ago")).assert(hasContentDescription("Online"))

        compose.mainClock.advanceTimeBy(70.seconds.inWholeMilliseconds)
        card("Kitchen").assert(hasText("1.42.0 · 19 min ago")).assert(hasContentDescription("Online"))

        compose.mainClock.advanceTimeBy(60.seconds.inWholeMilliseconds)
        card("Kitchen").assert(hasText("1.42.0 · 20 min ago")).assert(hasText("Last seen 14:46"))
    }

    @Test
    fun `shows the problem in red`() {
        show(tablet(status = STATUS.copy(problem = "No connection to Sonos")))

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("No connection to Sonos", useUnmergedTree = true).performSemanticsAction(
            SemanticsActions.GetTextLayoutResult
        ) {
            it(layouts)
        }
        val color = layouts.single().layoutInput.style.color
        assertTrue(color.red > 0.6f && color.green < 0.3f && color.blue < 0.3f, "The colour is $color")
    }

    @Test
    fun `has a red edge on the left only when it has a problem`() {
        show(
            tablet("Kitchen", id = "1", status = STATUS.copy(problem = "No connection to Sonos")),
            tablet("Hall", id = "2"),
            tablet("Study", id = "3", status = null),
        )

        assertEquals(RED, leftEdge("Kitchen"))
        assertNotEquals(RED, leftEdge("Hall"))
        assertNotEquals(RED, leftEdge("Study"))
    }

    @Test
    fun `reaches from one edge of the screen to the other`() {
        show(tablet())

        val row = card("Kitchen").getBoundsInRoot()

        assertEquals(0.dp, row.left)
        assertEquals(compose.onRoot().getBoundsInRoot().right, row.right)
    }

    @Test
    fun `has a badge for each Tailscale state`() =
        assertBadges(
            DeviceTailscale.entries,
            mapOf(
                DeviceTailscale.OFF to "Tailscale off",
                DeviceTailscale.NOT_JOINED to "Tailscale not joined",
                DeviceTailscale.WAITING to "Tailscale waiting",
                DeviceTailscale.JOINED to "Tailscale joined",
                DeviceTailscale.UNKNOWN to "Tailscale unknown",
            ),
        ) {
            STATUS.copy(tailscale = it)
        }

    @Test
    fun `has a badge for each screen state`() =
        assertBadges(
            DeviceScreen.entries,
            mapOf(
                DeviceScreen.AWAKE to "Screen awake",
                DeviceScreen.DIMMED to "Screen dimmed",
                DeviceScreen.ASLEEP to "Screen asleep",
                DeviceScreen.UNKNOWN to "Screen unknown",
            ),
        ) {
            STATUS.copy(screen = it)
        }

    @Test
    fun `has a badge for how far the player has come`() {
        val idle = STATUS.copy(playing = false)
        val badges =
            mapOf(
                "Playing" to STATUS,
                "Player active" to idle,
                "Player ready" to idle.copy(playerActive = false),
                "Player not ready" to idle.copy(playerActive = false, playerReady = false),
                "Spotify signed out" to idle.copy(playerActive = false, playerReady = false, spotifySignedIn = false),
            )

        assertBadges(badges.values, badges.entries.associate { (badge, status) -> status to badge }) { it }
    }

    @Test
    fun `shows the CPU temperature plainly below 70 degrees`() {
        show(tablet(vitals = VITALS.copy(cpuTempC = 69.9)))

        // Rounding it up would have it say 70 without the colour.
        val background = badgeColor("69 °C")
        assertNotEquals(AMBER, background)
        assertNotEquals(RED, background)
    }

    @Test
    fun `shows the CPU temperature in amber from 70 degrees`() {
        show(tablet(vitals = VITALS.copy(cpuTempC = 70.0)))

        assertEquals(AMBER, badgeColor("70 °C"))
    }

    @Test
    fun `shows the CPU temperature in amber up to 80 degrees`() {
        show(tablet(vitals = VITALS.copy(cpuTempC = 79.9)))

        assertEquals(AMBER, badgeColor("79 °C"))
    }

    @Test
    fun `shows the CPU temperature in red from 80 degrees`() {
        show(tablet(vitals = VITALS.copy(cpuTempC = 80.0)))

        assertEquals(RED, badgeColor("80 °C"))
    }

    @Test
    fun `warns only when it is throttled or short of power right now`() {
        show(
            tablet("Fine", id = "1"),
            tablet("Slow", id = "2", vitals = VITALS.copy(throttled = true)),
            tablet("Weak", id = "3", vitals = VITALS.copy(underVoltage = true)),
            tablet("Unsure", id = "4", vitals = VITALS.copy(throttled = null, underVoltage = null)),
        )

        card("Slow").assert(hasText("Throttled")).assert(!hasText("Under-voltage"))
        card("Weak").assert(hasText("Under-voltage")).assert(!hasText("Throttled"))
        for (name in listOf("Fine", "Unsure")) {
            card(name).assert(!hasText("Throttled")).assert(!hasText("Under-voltage"))
        }
        assertEquals(RED, badgeColor("Throttled"))
        assertEquals(RED, badgeColor("Under-voltage"))
    }

    @Test
    fun `shows an older tablet with what it has`() {
        show(tablet("Hall", age = 3.minutes, status = null, vitals = null))

        card("Hall").assert(hasText("1.42.0 · 3 min ago")).assert(hasContentDescription("Online"))
        for (text in listOf("null", "unknown", "Tailscale", "Screen", "Player", "°C")) {
            card("Hall").assert(!hasText(text, substring = true, ignoreCase = true))
        }
    }

    private fun show(vararg devices: Device) {
        val clock = compose.mainClock.testClock()
        compose.setContent {
            DeviceList(
                devices.toList(),
                DeviceEnvironment.PRODUCTION,
                onEnvironmentChange = {},
                clock = clock,
            )
        }
    }

    private fun card(name: String) = compose.onNodeWithText(name)

    private fun <T> assertBadges(states: Collection<T>, badges: Map<T, String>, status: (T) -> DeviceStatus) {
        assertEquals(states.toSet(), badges.keys)
        show(*badges.map { (state, badge) -> tablet("With $badge", id = badge, status = status(state)) }.toTypedArray())

        for (badge in badges.values) {
            card("With $badge").assert(hasText(badge))
            for (other in badges.values - badge) card("With $badge").assert(!hasText(other))
        }
    }

    private fun assertDot(description: String, color: Color) {
        card("Kitchen").assert(hasContentDescription(description))

        val pixels = compose.onNodeWithContentDescription(description, useUnmergedTree = true).captureRedrawn()
        assertEquals(color, pixels[pixels.width / 2, pixels.height / 2])
    }

    /** The colour behind the badge's text, in the middle of its top edge. */
    private fun badgeColor(text: String): Color {
        val pixels = compose.onNodeWithText(text, useUnmergedTree = true).captureRedrawn()
        return pixels[pixels.width / 2, 1]
    }

    /** The colour just inside the left edge of the tablet's row, halfway down it. */
    private fun leftEdge(name: String): Color {
        val pixels = card(name).captureRedrawn()
        return pixels[1, pixels.height / 2]
    }
}
