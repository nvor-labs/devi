package org.vorkinn.devi

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.devices.DeviceEnvironment

@OptIn(ExperimentalTestApi::class)
@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class DevicesTabTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val kitchen = tablet("Kitchen", id = "1").copy(receivedAt = Clock.System.now())
    private val workbench = tablet("Workbench", id = "2", environment = DeviceEnvironment.DEV)
    private val devices = MutableStateFlow(listOf(kitchen, workbench))
    private val containers = MutableStateFlow(listOf(container("caddy")))
    private val subscribers = MutableStateFlow(0)

    /** Runs [block] with [App] showing the Devices tab, from a local server. */
    private fun withDevicesTab(block: () -> Unit) {
        withServer(
            MutableStateFlow(listOf(pullRequest(1, "Add webhooks"))),
            devices = devices.countingSubscribers(),
            containers = containers.countingSubscribers(),
        ) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client) }
            waitFor("Add webhooks")
            compose.onNodeWithText("Devices").performClick()
            waitFor("Kitchen")
            block()
        }
    }

    private fun <T> Flow<T>.countingSubscribers() = onStart {
        subscribers.update { it + 1 }
    }
        .onCompletion { subscribers.update { it - 1 } }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 10_000)

    @Test
    fun `shows the server's tablets and follows updates`() = withDevicesTab {
        compose.onNodeWithText("Devices").assertIsSelected()
        compose.onNodeWithText("Add webhooks").assertDoesNotExist()
        compose.onNodeWithText("Workbench").assertDoesNotExist()

        devices.update { it + tablet("Hall", id = "3") }

        waitFor("Hall")
    }

    @Test
    fun `shows the containers too, and follows their updates`() = withDevicesTab {
        waitFor("caddy")

        containers.update { it + container("sonarr") }

        waitFor("sonarr")
    }

    @Test
    fun `comes back to what it knew, and only follows while it shows`() = withDevicesTab {
        compose.onNodeWithText("Dev").performClick()
        compose.onNodeWithText("Workbench").assertIsDisplayed()

        compose.onNodeWithText("Pull requests").performClick()
        compose.onNodeWithText("Add webhooks").assertIsDisplayed()
        compose.waitUntil(10_000) { subscribers.value == 0 }

        compose.onNodeWithText("Devices").performClick()
        compose.onNodeWithText("Workbench").assertIsDisplayed()
        compose.waitUntil(10_000) { subscribers.value == 2 }
    }

    @Test
    fun `tapping a tablet shows its detail, and both ways back return to the list`() = withDevicesTab {
        val backs =
            listOf(
                { compose.onNodeWithContentDescription("Back").performClick() },
                { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } },
            )
        for (back in backs) {
            compose.onNodeWithText("Kitchen").performClick()
            compose.onNode(hasText("Sonos group")).assertExists()
            compose.onNodeWithText("Pull requests").assertDoesNotExist()

            back()

            compose.waitUntilDoesNotExist(hasContentDescription("Back"), 10_000)
            compose.onNodeWithText("Kitchen").assertIsDisplayed()
        }
    }

    @Test
    fun `the open tablet follows updates, until it is removed`() = withDevicesTab {
        compose.onNodeWithText("Kitchen").performClick()

        devices.value = listOf(kitchen.copy(version = "2.0.0"))
        waitFor("2.0.0")

        devices.value = listOf(tablet("Hall", id = "3"))
        waitFor("Hall")
        compose.onNodeWithContentDescription("Back").assertDoesNotExist()
    }
}
