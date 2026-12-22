package org.vorkinn.devi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.ContainerStatus
import org.vorkinn.devi.devices.DeviceEnvironment

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class ContainerListTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `shows only the chosen environment's containers, under their host`() {
        val caddy = container("caddy", host = "countdown-prod")
        val sonarr = container("sonarr", host = "nikolai-server", environment = DeviceEnvironment.DEV)
        show(listOf(caddy, sonarr))

        compose.onNodeWithText("Prod").assertIsSelected()
        assertInOrder("Containers on countdown-prod", "caddy")
        compose.onNodeWithText("sonarr").assertDoesNotExist()

        compose.onNodeWithText("Dev").performClick()

        compose.onNodeWithText("Dev").assertIsSelected()
        assertInOrder("Containers on nikolai-server", "sonarr")
        compose.onNodeWithText("caddy").assertDoesNotExist()
    }

    @Test
    fun `puts the containers which need a look first, and sorts by name`() {
        show(
            listOf(
                container("redis"),
                container("caddy"),
                container("web", health = ContainerHealth.UNHEALTHY),
                container("backup", status = ContainerStatus.EXITED, exitCode = 1),
            )
        )

        assertInOrder("backup", "web", "caddy", "redis")
    }

    @Test
    fun `says that an environment has no containers, with the switch still there`() {
        show(listOf(container("caddy", environment = DeviceEnvironment.DEV)))

        compose.onNodeWithText("No containers here right now").assertIsDisplayed()

        compose.onNodeWithText("Dev").performClick()

        compose.onNodeWithText("caddy").assertIsDisplayed()
        compose.onNodeWithText("No containers here right now").assertDoesNotExist()
    }

    @Test
    fun `shows that it is loading until the first list arrives`() {
        show(null)

        compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
        compose.onNodeWithText("No containers here right now").assertDoesNotExist()
    }

    /** Checks that [texts] show from the top down. */
    private fun assertInOrder(vararg texts: String) {
        val tops = texts.map { compose.onNodeWithText(it).getBoundsInRoot().top }

        assertTrue(tops == tops.sorted() && tops.toSet().size == tops.size, "The tops, in order: $tops")
    }

    private fun show(containers: List<Container>?) {
        var environment by mutableStateOf(DeviceEnvironment.PRODUCTION)
        compose.setContent {
            ContainerList(containers, environment, onEnvironmentChange = { environment = it }, NO_RESTARTS)
        }
    }
}
