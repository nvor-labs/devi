package org.vorkinn.devi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.devices.DeviceEnvironment

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class ContainerLogsButtonTest {

    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<String>()
    private val browser =
        object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }

    private val redis = container("redis")

    /** @param restarts null for a list in which a restart never answers */
    private fun show(
        containers: List<Container>,
        environment: DeviceEnvironment = DeviceEnvironment.PRODUCTION,
        restarts: Restarts? = NO_RESTARTS,
    ) = compose.setContent {
        val scope = rememberCoroutineScope()
        val unanswered = remember { Restarts(scope) { awaitCancellation() } }
        CompositionLocalProvider(LocalUriHandler provides browser) {
            ContainerList(containers, environment, onEnvironmentChange = {}, restarts ?: unanswered)
        }
    }

    private fun logs(name: String) = compose.onNodeWithContentDescription("Logs of $name")

    private fun restart(name: String) = compose.onNodeWithContentDescription("Restart $name")

    @Test
    fun `opens the container's own logs, without asking or restarting anything`() {
        show(listOf(container("caddy"), redis))

        logs("redis").performClick()

        assertEquals(listOf(redis.logsUrl()), opened)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun `opens dev's VictoriaLogs for a container in dev`() {
        val sonarr = container("sonarr", host = "nikolai-server", environment = DeviceEnvironment.DEV)
        show(listOf(redis, sonarr), DeviceEnvironment.DEV)

        logs("sonarr").performClick()

        assertTrue(opened.single().startsWith("https://logs.countdown.build/"), "Opened $opened")
    }

    @Test
    fun `still opens the logs while the container restarts`() {
        show(listOf(redis), restarts = null)
        restart("redis").performClick()
        compose.onNode(hasText("Restart") and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
        restart("redis").assertIsNotEnabled()

        logs("redis").performClick()

        assertEquals(listOf(redis.logsUrl()), opened)
    }

    @Test
    fun `sits left of the restart button`() {
        show(listOf(redis))

        val logs = logs("redis").getBoundsInRoot()
        val restart = restart("redis").getBoundsInRoot()

        assertTrue(logs.right <= restart.left, "Logs ends at ${logs.right}, restart starts at ${restart.left}")
    }
}
