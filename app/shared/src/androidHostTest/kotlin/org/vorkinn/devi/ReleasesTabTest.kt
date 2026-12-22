package org.vorkinn.devi

import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.RunState
import org.vorkinn.devi.releases.StartResult

@OptIn(ExperimentalTestApi::class)
@Config(qualifiers = "w400dp-h2000dp") // Tall enough for a list to lay all its cards out.
@RunWith(RobolectricTestRunner::class)
class ReleasesTabTest {

    @get:Rule val compose = createComposeRule()

    private val countdown = project("countdown-server", release = AVAILABLE, promotion = promotion(version("v1.43.0")))
    private val projects = MutableStateFlow(listOf(countdown))
    private val jobs = MutableStateFlow(emptyMap<Long, List<Job>>())
    private val subscribers = MutableStateFlow(0)

    /** Runs [block] with [App] showing the Releases tab, from a local server. */
    private fun withReleasesTab(
        release: suspend (repo: String, tag: String, commit: String) -> StartResult = { _, _, _ ->
            StartResult.Started
        },
        promote: suspend (repo: String, tag: String) -> StartResult = { _, _ -> StartResult.Started },
        block: () -> Unit,
    ) {
        val served = projects.onStart { subscribers.update { it + 1 } }.onCompletion { subscribers.update { it - 1 } }
        withServer(
            MutableStateFlow(listOf(pullRequest(1, "Add webhooks"))),
            projects = served,
            jobs = jobs,
            release = release,
            promote = promote,
        ) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client) }
            waitFor("Add webhooks")
            compose.onNodeWithText("Releases").performClick()
            waitFor("countdown-server")
            block()
        }
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 10_000)

    @Test
    fun `shows the server's projects and follows updates`() = withReleasesTab {
        compose.onNodeWithText("Releases").assertIsSelected()
        compose.onNodeWithText("Add webhooks").assertDoesNotExist()

        projects.update { it + project("the-max-mix") }

        waitFor("the-max-mix")
    }

    @Test
    fun `follows the jobs of the runs`() = withReleasesTab {
        val run = workflowRun("Promote", state = RunState.RUNNING, id = 7)
        projects.update { listOf(project("the-max-mix", runs = listOf(run))) }
        jobs.update { mapOf(7L to listOf(job("check", RunState.RUNNING))) }
        waitFor("check")

        jobs.update { mapOf(7L to listOf(job("check"), job("deploy", needs = listOf(0)))) }

        waitFor("deploy")
    }

    @Test
    fun `comes back to what it knew, and only follows while it shows`() = withReleasesTab {
        compose.onNodeWithText("Pull requests").performClick()
        compose.onNodeWithText("Add webhooks").assertIsDisplayed()
        compose.waitUntil(10_000) { subscribers.value == 0 }

        compose.onNodeWithText("Releases").performClick()
        compose.onNodeWithText("countdown-server").assertIsDisplayed()
        compose.waitUntil(10_000) { subscribers.value == 1 }
    }

    @Test
    fun `releases what the user confirmed`() {
        val asked = CopyOnWriteArrayList<Triple<String, String, String>>()
        val release: suspend (String, String, String) -> StartResult = { repo, tag, commit ->
            asked += Triple(repo, tag, commit)
            StartResult.Started
        }

        withReleasesTab(release = release) {
            compose.onNodeWithText("Release").performClick()
            compose.onNodeWithText("Release v1.44.0").performClick()

            waitFor("Started releasing v1.44.0")
            assertEquals(listOf(Triple("nvor-labs/countdown-server", "v1.44.0", COMMIT)), asked.toList())
        }
    }

    @Test
    fun `a confirmed promotion goes through even if the tab is left, and says what came of it`() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Boolean>()
        val promote: suspend (String, String) -> StartResult = { _, _ ->
            try {
                started.complete(Unit)
                release.await()
                finished.complete(true)
            } finally {
                finished.complete(false)
            }
            StartResult.Refused("GitHub said no")
        }

        withReleasesTab(promote = promote) {
            compose.onNodeWithText("Promote").performClick()
            compose.onNodeWithText("Promote v1.43.0").performClick()
            compose.waitUntil(10_000) { started.isCompleted }

            compose.onNodeWithText("Pull requests").performClick()
            waitFor("Add webhooks")
            // Long enough for a cancellation to reach the server, if one were sent.
            assertFailsWith<ComposeTimeoutException> { compose.waitUntil(500) { finished.isCompleted } }
            compose.onNodeWithText("Releases").performClick()
            compose.onNodeWithText("Starting…").assertIsNotEnabled()
            compose.onNodeWithText("Pull requests").performClick()

            release.complete(Unit)
            compose.waitUntil(10_000) { finished.isCompleted }
            assertTrue(runBlocking { finished.await() })
            compose.onNodeWithText("Releases").performClick()
            waitFor("GitHub said no")
        }
    }
}
