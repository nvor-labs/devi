package org.vorkinn.devi

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.DeviceScreen
import org.vorkinn.devi.devices.DeviceTailscale
import org.vorkinn.devi.devices.DeviceVitals

@RunWith(RobolectricTestRunner::class)
class DeviceDetailScreenTest {

    @get:Rule val compose = createComposeRule()
    @get:Rule val britishTime = BritishTime()

    private fun show(device: Device) {
        val clock = compose.mainClock.testClock()
        compose.setContent {
            DeviceDetailScreen(
                device,
                onBack = {},
                onScreenshot = NO_SCREENSHOT,
                onCheckForUpdate = NO_UPDATE,
                clock = clock,
            )
        }
    }

    private fun assertRow(label: String, value: String) {
        compose.onNode(hasText(label) and hasText(value)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `shows every field`() {
        show(tablet(environment = DeviceEnvironment.DEV))

        compose.onNodeWithText("Kitchen").assertIsDisplayed()
        compose.onNodeWithText("Online").assertIsDisplayed()
        assertRow("ID", "a1b2c3d4e5f6")
        assertRow("Environment", "Dev")
        assertRow("Version", "1.42.0")
        assertRow("Last report", "2 Jan 2026, 15:01 (3 min ago)")
        assertRow("Spotify", "Signed in")
        assertRow("Player", "Ready")
        assertRow("Active player", "Yes")
        assertRow("Playing", "Yes")
        assertRow("Spotify plays on", "Kitchen tablet")
        assertRow("Sonos group", "Kitchen + Hall")
        assertRow("Problem", "None")
        assertRow("Screen", "Awake")
        assertRow("Tailscale", "Joined")
    }

    @Test
    fun `shows every vital`() {
        show(tablet())

        assertRow("CPU temperature", "54.3 °C")
        assertRow("Throttled", "No")
        assertRow("Under-voltage", "No")
        assertRow("Uptime", "1 d 2 h")
        assertRow("Free disk", "12.3 GB")
        assertRow("Available memory", "678 MB")
        assertRow("Wi-Fi signal", "−61 dBm")
    }

    @Test
    fun `shows the other side of every field`() {
        val status =
            STATUS.copy(
                spotifySignedIn = false,
                playerReady = false,
                playerActive = false,
                playing = false,
                activeDevice = null,
                sonosGroup = null,
                problem = "Spotify needs signing in to",
                screen = DeviceScreen.DIMMED,
                tailscale = DeviceTailscale.NOT_JOINED,
            )
        show(tablet(status = status, vitals = VITALS.copy(throttled = true, underVoltage = true, uptimeS = 3_900)))

        assertRow("Environment", "Production")
        assertRow("Spotify", "Signed out")
        assertRow("Player", "Not ready")
        assertRow("Active player", "No")
        assertRow("Playing", "No")
        assertRow("Spotify plays on", "Nothing")
        assertRow("Sonos group", "None")
        assertRow("Problem", "Spotify needs signing in to")
        assertRow("Screen", "Dimmed")
        assertRow("Tailscale", "Not joined")
        assertRow("Throttled", "Yes")
        assertRow("Under-voltage", "Yes")
        assertRow("Uptime", "1 h 5 min")
    }

    @Test
    fun `says which vitals the tablet couldn't read`() {
        show(tablet(vitals = DeviceVitals(null, null, null, null, null, null, null)))

        val vitals =
            listOf(
                "CPU temperature",
                "Throttled",
                "Under-voltage",
                "Uptime",
                "Free disk",
                "Available memory",
                "Wi-Fi signal",
            )
        for (vital in vitals) assertRow(vital, "Unknown")
    }

    @Test
    fun `shows an older tablet with what it has, and says why there is no more`() {
        show(tablet(name = null, status = null, vitals = null))

        assertRow("ID", "a1b2c3d4e5f6")
        assertRow("Version", "1.42.0")
        compose.onNodeWithText("This tablet's version is too old to report more").assertIsDisplayed()
        compose.onNodeWithText("Screen").assertDoesNotExist()
        compose.onNodeWithText("Uptime").assertDoesNotExist()
    }

    @Test
    fun `goes from online to last seen by itself`() {
        show(tablet(age = 19.minutes))
        compose.onNodeWithText("Online").assertIsDisplayed()

        compose.mainClock.advanceTimeBy(70.seconds.inWholeMilliseconds)

        compose.onNodeWithText("Last seen 14:45").assertIsDisplayed()
        assertRow("Last report", "2 Jan 2026, 14:45 (20 min ago)")
    }

    @Test
    fun `the back arrow goes back`() {
        var backs = 0
        compose.setContent {
            DeviceDetailScreen(
                tablet(),
                onBack = { backs++ },
                onScreenshot = NO_SCREENSHOT,
                onCheckForUpdate = NO_UPDATE,
            )
        }

        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals(1, backs)
    }
}
