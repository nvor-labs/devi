package org.vorkinn.devi

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.notifications.AnswerResult
import org.vorkinn.devi.notifications.Subject

@OptIn(ExperimentalTestApi::class)
@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class AlertsTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val webhooks = pullRequest(1, "Add webhooks")
    private val alerts =
        MutableStateFlow(
            listOf(
                alert("Backup failed", Subject.Sender("backup", "https://backup.vorkinn.org")),
                alert("Checks failed", Subject.PullRequest(webhooks.url)),
                alert("Merge conflict", Subject.PullRequest("https://github.com/nvor-labs/devi/pull/9")),
                alert("Unhealthy", Subject.Container(DeviceEnvironment.DEV, "nikolai-server", "sonarr")),
            )
        )
    private val subscribers = MutableStateFlow(0)
    private val answered = MutableStateFlow(emptyList<Pair<String, String>>())
    private var destination by mutableStateOf<Destination?>(null)

    /** Runs [block] with [App] showing its first tab, from a local server. */
    private fun withApp(block: () -> Unit) {
        val counted = alerts.onStart { subscribers.update { it + 1 } }.onCompletion { subscribers.update { it - 1 } }
        withServer(
            MutableStateFlow(listOf(webhooks)),
            detail = { detailOf(webhooks, body = "The description of $it") },
            containers = MutableStateFlow(listOf(container("sonarr", environment = DeviceEnvironment.DEV))),
            notifications = counted,
            answer = { id, choice ->
                answered.update { it + (id to choice) }
                if (id == "Gone") AnswerResult.GONE else AnswerResult.TAKEN
            },
        ) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client, destination = destination, onDestinationShow = { destination = null }) }
            waitFor("Add webhooks")
            block()
        }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 10_000)

    private fun openAlerts() {
        compose.onNodeWithContentDescription("Alerts").performClick()
        waitFor("Backup failed")
    }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private fun openedLink() = shadowOf(compose.activity).nextStartedActivity

    @Test
    fun `the bell opens the alerts, which follow updates`() = withApp {
        openAlerts()
        compose.onNodeWithText("Add webhooks").assertDoesNotExist()

        alerts.update { listOf(alert("Backup done", Subject.Sender("backup", null))) + it }

        waitFor("Backup done")
        compose.onNodeWithText("Backup done").assertIsDisplayed()
    }

    @Test
    fun `the back gesture returns to the tab, and the alerts are no longer followed`() = withApp {
        assertEquals(0, subscribers.value)
        openAlerts()

        back()

        waitFor("Add webhooks")
        compose.onNodeWithText("Backup failed").assertDoesNotExist()
        compose.waitUntil(10_000) { subscribers.value == 0 }
    }

    @Test
    fun `a sender's alert opens its link`() = withApp {
        openAlerts()

        compose.onNodeWithText("Backup failed").performClick()

        val intent = openedLink()
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://backup.vorkinn.org", intent.dataString)
    }

    @Test
    fun `a pull request opens in the app, and going back returns to the alerts and then the tab`() = withApp {
        openAlerts()

        compose.onNodeWithText("Checks failed").performClick()
        waitFor("The description of PR_1")
        assertNull(openedLink())

        back()
        waitFor("Backup failed")
        back()
        waitFor("Add webhooks")
        compose.onNodeWithText("Backup failed").assertDoesNotExist()
    }

    @Test
    fun `a pull request which is no longer open opens in the browser`() = withApp {
        openAlerts()

        compose.onNodeWithText("Merge conflict").performClick()

        assertEquals("https://github.com/nvor-labs/devi/pull/9", openedLink().dataString)
    }

    @Test
    fun `a container opens its environment on the Containers tab`() = withApp {
        openAlerts()

        compose.onNodeWithText("Unhealthy").performClick()

        waitFor("sonarr")
        compose.onNodeWithText("Containers").assertIsSelected()
        compose.onNodeWithText("Dev").assertIsSelected()
    }

    @Test
    fun `a choice tapped on the phone's notification is sent, and the alerts show`() = withApp {
        destination = Destination.Answer("Deploy?", "Approve")

        waitFor("Backup failed")
        compose.waitUntil(10_000) { answered.value == listOf("Deploy?" to "Approve") }
        assertNull(destination)
    }

    @Test
    fun `a choice tapped on the phone for a question which is gone says that it wasn't sent`() = withApp {
        destination = Destination.Answer("Gone", "Approve")

        waitFor("\"Approve\" wasn't sent. It can no longer be answered")
    }

    @Test
    fun `a choice tapped on a card is sent`() = withApp {
        alerts.update { listOf(alert("Deploy?", Subject.Sender("ci", null), choices = listOf("Approve", "Deny"))) + it }
        openAlerts()

        compose.onNodeWithText("Deny").performClick()

        compose.waitUntil(10_000) { answered.value == listOf("Deploy?" to "Deny") }
    }

    @Test
    fun `shows the alerts when asked to, in place of an open pull request`() = withApp {
        compose.onNodeWithText("Add webhooks").performClick()
        waitFor("The description of PR_1")

        destination = Destination.Alerts

        waitFor("Backup failed")
        assertNull(destination)
        compose.onNodeWithText("The description of PR_1").assertDoesNotExist()
    }
}
