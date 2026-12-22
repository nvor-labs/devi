package org.vorkinn.devi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.RestartResult
import org.vorkinn.devi.devices.DeviceEnvironment

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class ContainerRestartTest {

    @get:Rule val compose = createComposeRule()

    private val asked = mutableListOf<Container>()
    private val answer = CompletableDeferred<RestartResult>()

    private val redis = container("redis", host = "countdown-prod")
    private var containers by mutableStateOf<List<Container>?>(listOf(redis, container("caddy")))

    private fun show() = compose.setContent {
        val scope = rememberCoroutineScope()
        val restarts = remember {
            Restarts(scope) {
                asked += it
                answer.await()
            }
        }
        ContainerList(containers, DeviceEnvironment.PRODUCTION, onEnvironmentChange = {}, restarts)
    }

    private fun button(name: String = "redis") = compose.onNodeWithContentDescription("Restart $name")

    private fun inDialog(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    private fun confirmRestart() {
        button().performClick()
        inDialog("Restart").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `names the container and its host, and asks nothing until that's confirmed`() {
        show()

        button().performClick()

        inDialog("Restart redis on countdown-prod?").assertIsDisplayed()
        assertEquals(emptyList(), asked)

        inDialog("Restart").performClick()
        compose.waitForIdle()

        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(listOf(redis), asked)
    }

    @Test
    fun `cancelling asks nothing`() {
        show()

        button().performClick()
        inDialog("Cancel").performClick()

        compose.onNode(isDialog()).assertDoesNotExist()
        button().assertIsEnabled()
        assertEquals(emptyList(), asked)
    }

    @Test
    fun `can't be asked twice while it's being restarted, unlike the others`() {
        show()

        confirmRestart()

        compose.onNodeWithText("redis").assert(hasText("Restarting…"))
        button().assertIsNotEnabled()
        compose.onNodeWithText("caddy").assert(!hasText("Restarting…"))
        button("caddy").assertIsEnabled()
    }

    @Test
    fun `says that it has restarted until the host reports when it started`() {
        show()
        confirmRestart()
        answer.complete(RestartResult.Restarted)
        compose.onNodeWithText("redis").assert(hasText("Restarted"))

        // The host looked just before the restart.
        containers = listOf(redis.copy(reportedAt = redis.reportedAt + 1.minutes))
        compose.onNodeWithText("redis").assert(hasText("Restarted"))
        button().assertIsNotEnabled()

        containers = listOf(redis.copy(startedAt = START))
        compose.onNodeWithText("redis").assert(!hasText("Restarted"))
        button().assertIsEnabled()
    }

    @Test
    fun `stays off while it's being restarted, even once the host reports that it has started`() {
        show()
        confirmRestart()

        containers = listOf(redis.copy(startedAt = START))

        compose.onNodeWithText("redis").assert(hasText("Restarting…"))
        button().assertIsNotEnabled()
    }

    @Test
    fun `shows why it was refused and can be tried again`() {
        show()
        confirmRestart()

        answer.complete(RestartResult.Refused("No such container"))

        compose.onNodeWithText("redis").assert(hasText("No such container"))
        confirmRestart()
        assertEquals(listOf(redis, redis), asked)
    }

    @Test
    fun `goes on while the container is out of the list`() {
        show()
        confirmRestart()

        containers = emptyList()
        compose.waitForIdle()
        answer.complete(RestartResult.Restarted)
        containers = listOf(redis)

        compose.onNodeWithText("redis").assert(hasText("Restarted"))
    }
}
