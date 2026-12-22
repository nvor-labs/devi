package org.vorkinn.devi

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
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
    private val answers = mutableListOf<Pair<String, String>>()
    private val question = Subject.Sender("ci", null)
    private var backs = 0

    private val link = Subject.Sender("backup", "https://backup.vorkinn.org")
    private val pullRequest = Subject.PullRequest("https://github.com/nvor-labs/devi/pull/1")
    private val container = Subject.Container(DeviceEnvironment.DEV, "nikolai-server", "caddy")

    private fun show(vararg alerts: SentNotification) = show(alerts.toList())

    private fun show(
        alerts: List<SentNotification>?,
        notice: String? = null,
        answering: (String) -> Answering? = { null },
    ) {
        val clock = compose.mainClock.testClock()
        compose.setContent {
            AlertsScreen(
                alerts,
                onOpen = { opened += it },
                onBack = { backs++ },
                clock = clock,
                answering = answering,
                notice = notice,
                onAnswer = { alert, choice -> answers += alert.id to choice },
            )
        }
    }

    @Test
    fun `a question has a button for each choice, which answers it`() {
        show(alert("Deploy?", question, choices = listOf("Approve", "Deny")), alert("Backup failed", link))

        compose.onNodeWithText("Approve").assertIsDisplayed()
        compose.onNodeWithText("Deny").performClick()

        assertEquals(listOf("Deploy?" to "Deny"), answers)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun `an answered question says what was chosen, and has no buttons`() {
        show(alert("Deploy?", question, choices = listOf("Approve", "Deny"), answer = "Approve"))

        compose.onNodeWithText("Deploy?").assert(hasText("You chose Approve"))
        compose.onNodeWithText("Deny").assertDoesNotExist()
    }

    @Test
    fun `an answer which wasn't taken for an alert that's gone shows above the others`() {
        show(listOf(alert("Backup failed", link)), notice = "\"Approve\" wasn't sent. It can no longer be answered")

        compose.onNodeWithText("\"Approve\" wasn't sent. It can no longer be answered").assertIsDisplayed()
        compose.onNodeWithText("Backup failed").assertIsDisplayed()
    }

    @Test
    fun `the buttons are off while an answer is on its way`() {
        show(listOf(alert("Deploy?", question, choices = listOf("Approve", "Deny")))) { Answering("Approve", null) }

        compose.onNodeWithText("Approve").assertIsNotEnabled()
        compose.onNodeWithText("Deny").assertIsNotEnabled()
    }

    @Test
    fun `an answer which didn't arrive says why, and can be given again`() {
        show(listOf(alert("Deploy?", question, choices = listOf("Approve", "Deny")))) {
            Answering("Approve", "No answer from the server")
        }

        compose.onNodeWithText("No answer from the server").assertIsDisplayed()
        compose.onNodeWithText("Approve").performClick()

        assertEquals(listOf("Deploy?" to "Approve"), answers)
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

    @Test
    fun `shows that it is loading in the middle of the screen's width`() {
        show(null)

        val spinner = compose.onNodeWithContentDescription("Loading").getBoundsInRoot()
        val screen = compose.onRoot().getBoundsInRoot()

        assertEquals((screen.left + screen.right).value / 2, (spinner.left + spinner.right).value / 2, 1f)
    }

    @Test
    fun `an alert spans the screen from edge to edge, whether or not it can be tapped`() {
        show(alert("Backup failed", link), alert("Backup done", link.copy(link = null)))

        val screen = compose.onRoot().getBoundsInRoot()
        for (title in listOf("Backup failed", "Backup done")) {
            val row = compose.onNodeWithText(title).getBoundsInRoot()
            assertEquals(0.dp, row.left, "The left edge of $title")
            assertEquals(screen.right, row.right, "The right edge of $title")
        }
    }

    @Test
    fun `what is said above the alerts lines up with what they say`() {
        show(listOf(alert("Backup failed", link)), notice = "\"Approve\" wasn't sent. It can no longer be answered")

        val notice = compose.onNodeWithText("\"Approve\" wasn't sent. It can no longer be answered").getBoundsInRoot()
        val title = compose.onNodeWithText("Backup failed", useUnmergedTree = true).getBoundsInRoot()

        assertEquals(title.left, notice.left)
        assertTrue(notice.bottom < title.top, "It ends at ${notice.bottom}, and the alert starts at ${title.top}")
    }
}
