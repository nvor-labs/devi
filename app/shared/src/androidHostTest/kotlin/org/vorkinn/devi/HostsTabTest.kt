package org.vorkinn.devi

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class HostsTabTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val hosts = MutableStateFlow(listOf(host("nikolai-server")))
    private val subscribers = MutableStateFlow(0)

    /** Runs [block] with [App] showing the Hosts tab, from a local server. */
    private fun withHostsTab(block: () -> Unit) {
        val counted = hosts.onStart { subscribers.update { it + 1 } }.onCompletion { subscribers.update { it - 1 } }
        withServer(MutableStateFlow(listOf(pullRequest(1, "Add webhooks"))), hosts = counted) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client) }
            waitFor("Add webhooks")
            compose.onNodeWithText("Hosts").performClick()
            waitFor("nikolai-server")
            block()
        }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 10_000)

    @Test
    fun `shows the server's hosts and follows updates`() = withHostsTab {
        compose.onNodeWithText("Hosts").assertIsSelected()
        compose.onNodeWithText("Add webhooks").assertDoesNotExist()

        hosts.update { it + host("media-server") }

        waitFor("media-server")
    }

    @Test
    fun `comes back to what it knew, and only follows while it shows`() = withHostsTab {
        compose.onNodeWithText("Pull requests").performClick()
        compose.waitUntil(10_000) { subscribers.value == 0 }

        compose.onNodeWithText("Hosts").performClick()
        compose.onNodeWithText("nikolai-server").assertIsDisplayed()
        compose.waitUntil(10_000) { subscribers.value == 1 }
    }
}
