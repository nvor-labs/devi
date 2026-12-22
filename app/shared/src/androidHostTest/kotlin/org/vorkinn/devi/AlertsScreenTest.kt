package org.vorkinn.devi

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.notifications.SentNotification
import org.vorkinn.devi.notifications.Subject

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class AlertsScreenTest {

    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<Subject>()
    private var backs = 0

    private val link = Subject.Sender("backup", "https://backup.vorkinn.org")
    private val pullRequest = Subject.PullRequest("https://github.com/nvor-labs/devi/pull/1")
    private val container = Subject.Container(DeviceEnvironment.DEV, "nikolai-server", "caddy")

    private fun show(vararg alerts: SentNotification) = show(alerts.toList())

    private fun show(alerts: List<SentNotification>?) {
        val clock = compose.mainClock.testClock()
        compose.setContent { AlertsScreen(alerts, onOpen = { opened += it }, onBack = { backs++ }, clock = clock) }
    }

    @Test
    fun `an alert has its title, its message, who sent it and when`() {
        show(alert("Backup failed", link, body = "Disk full", age = 3.hours))

        compose.onNodeWithText("Backup failed").assert(hasText("Disk full")).assert(hasText("backup · 3 h ago"))
    }

    @Test
    fun `those from Devi itself say what they're about`() {
        show(alert("Checks failed", pullRequest), alert("Container unhealthy", container))

        compose.onNodeWithText("Checks failed").assert(hasText("Pull requests · 5 min ago"))
        compose.onNodeWithText("Container unhealthy").assert(hasText("Containers · 5 min ago"))
    }

    @Test
    fun `keeps the server's order`() {
        show(alert("Newest", link), alert("Older", link), alert("Oldest", link))

        val tops = listOf("Newest", "Older", "Oldest").map { compose.onNodeWithText(it).getBoundsInRoot().top }
        assertTrue(tops == tops.sorted() && tops.toSet().size == 3, "The tops, in order: $tops")
    }

    @Test
    fun `tapping an alert opens what it's about`() {
        show(alert("Backup failed", link), alert("Checks failed", pullRequest), alert("Unhealthy", container))

        listOf("Backup failed", "Checks failed", "Unhealthy").forEach { compose.onNodeWithText(it).performClick() }

        assertEquals(listOf(link, pullRequest, container), opened)
    }

    @Test
    fun `only an alert with something to open can be tapped`() {
        show(alert("Backup failed", link), alert("Backup done", link.copy(link = null)))

        compose.onNodeWithText("Backup failed").assertHasClickAction()
        compose.onNodeWithText("Backup done").assertHasNoClickAction()
    }

    @Test
    fun `the back arrow goes back`() {
        show()

        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals(1, backs)
    }

    @Test
    fun `says that there are no alerts`() {
        show()

        compose.onNodeWithText("No alerts yet").assertIsDisplayed()
    }

    @Test
    fun `shows that it is loading until the first list arrives`() {
        show(null)

        compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
        compose.onNodeWithText("No alerts yet").assertDoesNotExist()
    }
}
