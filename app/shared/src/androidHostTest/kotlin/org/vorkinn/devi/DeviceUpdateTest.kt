package org.vorkinn.devi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.UpdateResult

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for the whole page.
@RunWith(RobolectricTestRunner::class)
class DeviceUpdateTest {

    @get:Rule val compose = createComposeRule()

    private val asked = mutableListOf<String>()
    private var answer = CompletableDeferred<UpdateResult>()
    private var device by mutableStateOf<Device?>(tablet())

    private fun show() = compose.setContent {
        DeviceDetailScreen(
            device,
            onBack = {},
            onScreenshot = NO_SCREENSHOT,
            onCheckForUpdate = {
                asked += it
                answer.await()
            },
        )
    }

    private fun button() = compose.onNodeWithText("Check for update")

    private fun assertSays(text: String, result: UpdateResult) {
        answer = CompletableDeferred(result)
        button().performClick()
        compose.onNodeWithText(text).assertExists()
    }

    @Test
    fun `is under the button for a screenshot`() {
        show()

        val screenshot = compose.onNodeWithText("Take screenshot").getBoundsInRoot()
        assertTrue(button().getBoundsInRoot().top >= screenshot.bottom)
    }

    @Test
    fun `asks this tablet, and not again until there is an answer`() {
        show()

        button().performClick()

        compose.onNodeWithText("Checking for update…").assertIsNotEnabled()
        assertEquals(listOf(tablet().id), asked)

        answer.complete(UpdateResult.UpToDate)
        compose.onNodeWithText("Up to date").assertExists()
        button().assertIsEnabled()
    }

    @Test
    fun `says what the tablet does`() {
        show()

        assertSays("Up to date", UpdateResult.UpToDate)
        assertSays(
            "Installing v2.139.0. The tablet restarts into it, unless someone there puts it off",
            UpdateResult.Installing("v2.139.0"),
        )
        assertSays(
            "v2.139.0 is installed. The tablet restarts into it, unless someone there puts it off",
            UpdateResult.Installed("v2.139.0"),
        )
        assertSays("The tablet is still checking, and installs what it finds", UpdateResult.Started)
        assertSays("The tablet didn't answer", UpdateResult.Refused("The tablet didn't answer"))
    }

    @Test
    fun `forgets the last answer while it asks again`() {
        show()
        assertSays("Up to date", UpdateResult.UpToDate)

        answer = CompletableDeferred()
        button().performClick()

        compose.onNodeWithText("Up to date").assertDoesNotExist()
    }

    @Test
    fun `doesn't show one tablet's answer for another`() {
        show()
        assertSays("Up to date", UpdateResult.UpToDate)

        device = tablet().copy(id = "0a1b2c3d4e5f")

        compose.onNodeWithText("Up to date").assertDoesNotExist()
    }
}
