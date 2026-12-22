package org.vorkinn.devi

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.ReleaseAction
import org.vorkinn.devi.releases.RunState

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class ReleaseListTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `shows that it is loading until the first list arrives`() {
        show(null)

        compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
        compose.onNodeWithText("No projects here yet").assertDoesNotExist()
    }

    @Test
    fun `shows that it is loading halfway across the screen`() {
        show(null)

        val loading = compose.onNodeWithContentDescription("Loading").getBoundsInRoot()
        val screen = compose.onRoot().getBoundsInRoot()
        // Half a pixel off is as close as an indicator of an odd width gets.
        assertEquals(middle(screen), middle(loading), absoluteTolerance = 1f)
    }

    @Test
    fun `says that there are no projects`() {
        show(emptyList())

        compose.onNodeWithText("No projects here yet").assertIsDisplayed()
        compose.onNodeWithContentDescription("Loading").assertDoesNotExist()
    }

    @Test
    fun `puts the projects with something to start first, and sorts by name`() {
        val failed = listOf(workflowRun(state = RunState.FAILED))
        val projects =
            listOf(
                project("devi", runs = failed),
                project("Attic", runs = failed),
                project("the-max-mix", promotion = promotion()),
                project("Countdown", release = AVAILABLE),
                project("countdown-server", release = ReleaseAction.Disabled("Nothing new"), runs = failed),
            )
        show(projects)

        val topDown = projects.map { it.repo.removePrefix("nvor-labs/") }.sortedBy { top(it) }
        assertEquals(listOf("Countdown", "countdown-server", "the-max-mix", "Attic", "devi"), topDown)
    }

    @Test
    fun `lets a project reach from one edge of the screen to the other`() {
        show(listOf(project(runs = listOf(workflowRun()))))

        val row = compose.onNodeWithText("Release v1.43.0").getBoundsInRoot()
        assertEquals(0.dp, row.left)
        assertEquals(compose.onRoot().getBoundsInRoot().right, row.right)
    }

    @Test
    fun `keeps the ages up to date`() {
        show(listOf(project(latest = version("v1.43.0", age = 3.minutes))))
        compose.onNodeWithText("Latest v1.43.0 · 3 min ago").assertIsDisplayed()

        compose.mainClock.advanceTimeBy(1.minutes.inWholeMilliseconds)

        compose.onNodeWithText("Latest v1.43.0 · 4 min ago").assertIsDisplayed()
    }

    private fun top(text: String) = compose.onNodeWithText(text).getBoundsInRoot().top

    /** How far across the screen the middle of [bounds] is, in dp. */
    private fun middle(bounds: DpRect) = (bounds.left + bounds.right).value / 2

    private fun show(projects: List<Project>?) {
        val clock = compose.mainClock.testClock()
        compose.setContent { ReleaseList(projects, emptyMap(), noStarts(), clock = clock) }
    }
}
