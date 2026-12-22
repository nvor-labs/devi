package org.vorkinn.devi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.RunState

private const val RUN_URL = "https://github.com/nvor-labs/countdown-server/actions/runs/1"

@Config(qualifiers = "w400dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class RunRowTest {

    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<String>()
    private var run by mutableStateOf(workflowRun("Promote"))
    private val jobs =
        listOf(
            job("check", took = 8.seconds),
            job("lint"),
            job("approve", RunState.WAITING_FOR_APPROVAL, needs = listOf(0, 1), url = null),
            job("deploy", state = null, needs = listOf(2), url = null),
        )

    @Test
    fun `an unfinished run starts with its jobs open`() {
        show(RunState.RUNNING)
        compose.onNodeWithText("check").assertIsDisplayed()
    }

    @Test
    fun `a failed run starts with its jobs open`() {
        show(RunState.FAILED)
        compose.onNodeWithText("check").assertIsDisplayed()
    }

    @Test
    fun `any other run is folded until it's tapped`() {
        show(RunState.PASSED)
        compose.onNodeWithText("check").assertDoesNotExist()

        row().assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("check").assertIsDisplayed()

        row().performClick()
        compose.onNodeWithText("check").assertDoesNotExist()
        assertEquals(emptyList(), opened)
    }

    @Test
    fun `stays open when it finishes`() {
        show(RunState.RUNNING)

        run = workflowRun("Promote", state = RunState.PASSED)

        compose.onNodeWithText("Passed · 1 h ago").assertIsDisplayed()
        compose.onNodeWithText("check").assertIsDisplayed()
    }

    @Test
    fun `opens on GitHub by its button`() {
        show(RunState.RUNNING)

        compose.onNodeWithContentDescription("Open Promote v1.43.0 on GitHub").performClick()

        assertEquals(listOf(RUN_URL), opened)
    }

    @Test
    fun `a job opens its own page, or the run's if it has none to look at`() {
        show(RunState.WAITING_FOR_APPROVAL)

        compose.onNodeWithText("check").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithText("approve").performClick()

        assertEquals(listOf("https://github.com/jobs/check", RUN_URL), opened)
    }

    @Test
    fun `puts each job below those it needs, and says which those are`() {
        show(RunState.WAITING_FOR_APPROVAL)
        fun bounds(name: String) = compose.onNodeWithText(name).getBoundsInRoot()

        assertEquals(bounds("check").top, bounds("lint").top)
        assertTrue(bounds("check").right <= bounds("lint").left)
        assertTrue(bounds("check").bottom < bounds("approve").top)
        assertTrue(bounds("approve").bottom < bounds("deploy").top)
        compose.onNodeWithText("approve").assert(hasStateDescription("After check, lint"))
        compose.onNodeWithText("check").assert(hasNoStateDescription())
    }

    @Test
    fun `says what became of each job and how long it took`() {
        val states =
            mapOf(
                job("a", took = 8.seconds) to "Passed · 8 s",
                job("a", RunState.FAILED, took = 3.minutes + 5.seconds) to "Failed · 3 min",
                job("a", RunState.RUNNING, took = null) to "Running · 5 min",
                job("a", RunState.RUNNING, took = null).copy(startedAt = START - 5.seconds) to "Running",
                job("a", RunState.RUNNING, took = null).copy(variants = 6, finishedVariants = 4) to "4 of 6 done",
                job("a", RunState.WAITING_FOR_APPROVAL, took = null) to "Waiting for approval",
                job("a", RunState.SKIPPED).copy(startedAt = null, finishedAt = null) to "Skipped",
                job("a", state = null).copy(startedAt = null, finishedAt = null) to "Not started",
            )

        assertEquals(states.values.toList(), states.keys.map { it.stateInWords(START) })
    }

    @Test
    fun `counts the variants of a job`() {
        show(RunState.RUNNING, listOf(job("build-image").copy(variants = 4, finishedVariants = 4)))

        compose.onNodeWithText("build-image ×4").assertIsDisplayed()
    }

    private fun show(state: RunState, jobs: List<Job> = this.jobs) {
        val browser =
            object : UriHandler {
                override fun openUri(uri: String) {
                    opened += uri
                }
            }
        run = workflowRun("Promote", state = state)
        compose.setContent { CompositionLocalProvider(LocalUriHandler provides browser) { RunRow(run, jobs, START) } }
    }

    private fun row() = compose.onNode(hasText("Promote v1.43.0"))

    private fun hasNoStateDescription() =
        SemanticsMatcher("has no state description") {
            SemanticsProperties.StateDescription !in it.config
        }
}
