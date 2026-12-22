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
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.ContainerStatus
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class DeviceListTest {

    @get:Rule val compose = createComposeRule()

    private val kitchen = tablet("Kitchen", id = "1")
    private val workbench = tablet("Workbench", id = "2", environment = DeviceEnvironment.DEV)

    @Test
    fun `shows only the chosen environment's tablets`() {
        show(listOf(kitchen, workbench))

        compose.onNodeWithText("Prod").assertIsSelected()
        compose.onNodeWithText("Kitchen").assertIsDisplayed()
        compose.onNodeWithText("Workbench").assertDoesNotExist()

        compose.onNodeWithText("Dev").performClick()

        compose.onNodeWithText("Dev").assertIsSelected()
        compose.onNodeWithText("Workbench").assertIsDisplayed()
        compose.onNodeWithText("Kitchen").assertDoesNotExist()
    }

    @Test
    fun `says that an environment has no tablets yet, with the switch still there`() {
        show(emptyList())

        compose.onNodeWithText("No tablets here yet").assertIsDisplayed()
        compose.onNodeWithText("Tablets show up here once they report to countdown.run.").assertIsDisplayed()

        compose.onNodeWithText("Dev").performClick()

        compose.onNodeWithText("No tablets here yet").assertIsDisplayed()
        compose.onNodeWithText("Tablets show up here once they report to countdown.build.").assertIsDisplayed()
    }

    @Test
    fun `shows that it is loading until the first list arrives`() {
        show(null)

        compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
        compose.onNodeWithText("No tablets here yet").assertDoesNotExist()
    }

    @Test
    fun `sorts by name, whatever its case, and puts the nameless last`() {
        val names = listOf(null, "kitchen", "Study", "Attic")
        show(names.mapIndexed { i, name -> tablet(name, id = "id-$i") })

        assertInOrder("Attic", "kitchen", "Study", "id-0")
    }

    @Test
    fun `shows only the chosen environment's containers, under their host`() {
        val caddy = container("caddy", host = "countdown-prod")
        val sonarr = container("sonarr", host = "nikolai-server", environment = DeviceEnvironment.DEV)
        show(listOf(kitchen), listOf(caddy, sonarr))

        assertInOrder("Tablets", "Kitchen", "Containers on countdown-prod", "caddy")
        compose.onNodeWithText("sonarr").assertDoesNotExist()

        compose.onNodeWithText("Dev").performClick()

        assertInOrder("Tablets", "No tablets here yet", "Containers on nikolai-server", "sonarr")
        compose.onNodeWithText("caddy").assertDoesNotExist()
    }

    @Test
    fun `puts the containers which need a look first, and sorts by name`() {
        val containers =
            listOf(
                container("redis"),
                container("caddy"),
                container("web", health = ContainerHealth.UNHEALTHY),
                container("backup", status = ContainerStatus.EXITED, exitCode = 1),
            )
        show(listOf(kitchen), containers)

        assertInOrder("backup", "web", "caddy", "redis")
    }

    @Test
    fun `says that there are no containers, but not before it knows`() {
        var containers by mutableStateOf<List<Container>?>(null)
        compose.setContent {
            DeviceList(listOf(kitchen), containers, DeviceEnvironment.PRODUCTION, onEnvironmentChange = {})
        }
        compose.onNodeWithText("Kitchen").assertIsDisplayed()
        compose.onNodeWithText("Containers", substring = true).assertDoesNotExist()

        containers = emptyList()

        compose.onNodeWithText("No containers here right now").assertIsDisplayed()
    }

    @Test
    fun `tapping a tablet opens it by ID`() {
        val opened = mutableListOf<String>()
        compose.setContent {
            DeviceList(
                listOf(kitchen),
                containers = null,
                DeviceEnvironment.PRODUCTION,
                onEnvironmentChange = {},
                onOpen = { opened += it },
            )
        }

        compose.onNodeWithText("Kitchen").performClick()

        assertEquals(listOf("1"), opened)
    }

    /** Checks that [texts] show from the top down. */
    private fun assertInOrder(vararg texts: String) {
        val tops = texts.map { compose.onNodeWithText(it).getBoundsInRoot().top }

        assertTrue(tops == tops.sorted() && tops.toSet().size == tops.size, "The tops, in order: $tops")
    }

    private fun show(devices: List<Device>?, containers: List<Container>? = null) {
        var environment by mutableStateOf(DeviceEnvironment.PRODUCTION)
        compose.setContent {
            DeviceList(devices, containers, environment, onEnvironmentChange = { environment = it })
        }
    }
}
