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
    fun `tapping a tablet opens it by ID`() {
        val opened = mutableListOf<String>()
        compose.setContent {
            DeviceList(
                listOf(kitchen),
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

    private fun show(devices: List<Device>?) {
        var environment by mutableStateOf(DeviceEnvironment.PRODUCTION)
        compose.setContent {
            DeviceList(devices, environment, onEnvironmentChange = { environment = it })
        }
    }
}
