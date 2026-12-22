package org.vorkinn.devi

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.containers.RestartResult
import org.vorkinn.devi.devices.DeviceEnvironment

@OptIn(ExperimentalTestApi::class)
@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class ContainersTabTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val devices = MutableStateFlow(listOf(tablet("Kitchen", id = "1")))
    private val containers =
        MutableStateFlow(listOf(container("caddy"), container("sonarr", environment = DeviceEnvironment.DEV)))
    private val subscribers = MutableStateFlow(0)
    private val restarting = MutableStateFlow(emptyList<Triple<DeviceEnvironment, String, String>>())
    private val restarted = CompletableDeferred<RestartResult>()

    /** Runs [block] with [App] showing the Containers tab, from a local server. */
    private fun withContainersTab(block: () -> Unit) {
        val counted =
            containers.onStart { subscribers.update { it + 1 } }.onCompletion { subscribers.update { it - 1 } }
        withServer(
            MutableStateFlow(listOf(pullRequest(1, "Add webhooks"))),
            devices = devices,
            containers = counted,
            restart = { environment, host, name ->
                restarting.update { it + Triple(environment, host, name) }
                restarted.await()
            },
        ) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client) }
            waitFor("Add webhooks")
            compose.onNodeWithText("Containers").performClick()
            waitFor("caddy")
            block()
        }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 10_000)

    @Test
    fun `shows the server's containers and follows updates`() = withContainersTab {
        compose.onNodeWithText("Containers").assertIsSelected()
        compose.onNodeWithText("Add webhooks").assertDoesNotExist()

        containers.update { it + container("redis") }

        waitFor("redis")
    }

    @Test
    fun `leaves the Devices tab to the tablets, in the same environment`() = withContainersTab {
        compose.onNodeWithText("Dev").performClick()
        compose.onNodeWithText("sonarr").assertIsDisplayed()

        compose.onNodeWithText("Devices").performClick()

        waitFor("No tablets here yet")
        compose.onNodeWithText("Dev").assertIsSelected()
        compose.onNodeWithText("sonarr").assertDoesNotExist()
    }

    @Test
    fun `goes on restarting a container while another tab shows`() = withContainersTab {
        compose.onNodeWithContentDescription("Restart caddy").performClick()
        compose.onNode(hasText("Restart") and hasAnyAncestor(isDialog())).performClick()
        compose.waitUntil(10_000) { restarting.value.isNotEmpty() }

        compose.onNodeWithText("Devices").performClick()
        waitFor("Kitchen")
        restarted.complete(RestartResult.Refused("No such container"))
        compose.onNodeWithText("Containers").performClick()

        waitFor("No such container")
        assertEquals(
            listOf(Triple(DeviceEnvironment.PRODUCTION, "countdown-prod", "caddy")),
            restarting.value,
        )
    }

    @Test
    fun `shows an environment's containers when asked to, in place of an open pull request`() {
        var destination by mutableStateOf<Destination?>(null)
        withServer(MutableStateFlow(listOf(pullRequest(1, "Add webhooks"))), containers = containers) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client, destination = destination, onDestinationShow = { destination = null }) }
            waitFor("Add webhooks")
            compose.onNodeWithText("Add webhooks").performClick()
            compose.waitUntilAtLeastOneExists(hasContentDescription("Back"), 10_000)

            destination = Destination.Containers(DeviceEnvironment.DEV)

            waitFor("sonarr")
            compose.onNodeWithText("Dev").assertIsSelected()
            assertNull(destination)
        }
    }

    @Test
    fun `comes back to what it knew, and only follows while it shows`() = withContainersTab {
        compose.onNodeWithText("Pull requests").performClick()
        compose.waitUntil(10_000) { subscribers.value == 0 }

        compose.onNodeWithText("Containers").performClick()
        compose.onNodeWithText("caddy").assertIsDisplayed()
        compose.waitUntil(10_000) { subscribers.value == 1 }
    }
}
