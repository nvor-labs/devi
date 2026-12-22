package org.vorkinn.devi.releases

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

class ReleaseStoreTest {

    private val gitHub = FakeGitHub()
    private val runsPath = "GET /repos/$SERVER_REPO/actions/workflows/release.yml/runs"

    init {
        gitHub.repositories[SERVER_REPO] = repositoryJson(tags = mapOf("v1.0.0" to "older"))
    }

    @AfterTest fun closeServer() = gitHub.close()

    @Test
    fun `every project is read at the start, in the order of their names`() {
        gitHub.repositories["nvor-labs/countdown"] = repositoryJson("nvor-labs/countdown")
        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release v1.0.0"))

        withStore {
            val projects = await { it.isNotEmpty() }

            assertEquals(listOf("nvor-labs/countdown", SERVER_REPO), projects.map { it.repo })
            assertEquals(listOf("Release v1.0.0"), projects.last().runs.map { it.title })
        }
    }

    @Test
    fun `there's nothing to see until GitHub has answered, which is asked again soon`() {
        gitHub.answers["POST /graphql"] = refusal(500, "Oops")

        withStore(pollInterval = 50.milliseconds) {
            assertEquals(null, withTimeoutOrNull(300.milliseconds) { projects.first() })

            gitHub.answers.clear()

            await { it.isNotEmpty() }
        }
    }

    @Test
    fun `a change to one project never shows it as the only one`() {
        gitHub.repositories["nvor-labs/countdown"] = repositoryJson("nvor-labs/countdown")
        gitHub.answers["POST /graphql"] = refusal(500, "Oops")

        withStore {
            withTimeout(10.seconds) { while (gitHub.requests.isEmpty()) delay(10.milliseconds) }
            gitHub.answers.clear()
            refresh(SERVER_REPO)

            assertEquals(2, await { it.isNotEmpty() }.size)
        }
    }

    @Test
    fun `a change to one project has only that read again`() {
        gitHub.repositories["nvor-labs/countdown"] = repositoryJson("nvor-labs/countdown")

        withStore {
            await { it.size == 2 }
            gitHub.requests.clear()
            gitHub.repositories[SERVER_REPO] = repositoryJson(tags = mapOf("v1.1.0" to "older"))

            repeat(3) { refresh(SERVER_REPO) }

            await { projects -> projects.any { it.latest?.tag == "v1.1.0" } }
            assertEquals(emptyList(), gitHub.requests.filter { "countdown/" in it })
            // A burst of changes is read once.
            assertEquals(1, gitHub.requests.count { "/graphql" in it })
        }
    }

    @Test
    fun `a project which no longer releases goes, and a new one comes`() = withStore {
        await { it.isNotEmpty() }

        gitHub.repositories[SERVER_REPO] = repositoryJson(workflows = emptyMap())
        refresh(SERVER_REPO)
        await { it.isEmpty() }

        gitHub.repositories["nvor-labs/new"] = repositoryJson("nvor-labs/new")
        refresh("nvor-labs/new")
        await { projects -> projects.map { it.repo } == listOf("nvor-labs/new") }
    }

    @Test
    fun `a failed read keeps what there was`() = withStore {
        val before = await { it.isNotEmpty() }

        gitHub.answers["POST /graphql"] = refusal(500, "Oops")
        gitHub.requests.clear()
        refresh(SERVER_REPO)
        withTimeout(10.seconds) { while (gitHub.requests.isEmpty()) delay(10.milliseconds) }
        delay(100.milliseconds)

        assertEquals(before, projects.first())
    }

    @Test
    fun `a project whose runs can't be read keeps those it had`() {
        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release v1.0.0"))
        withStore {
            await { it.isNotEmpty() }

            gitHub.answers[runsPath] = refusal(403, "Not allowed")
            gitHub.repositories[SERVER_REPO] = repositoryJson(tags = mapOf("v1.1.0" to "older"))
            refresh(SERVER_REPO)

            val project = await { it.single().latest?.tag == "v1.1.0" }.single()
            assertEquals(listOf("Release v1.0.0"), project.runs.map { it.title })
        }
    }

    @Test
    fun `without the permission to read runs there are still versions`() {
        gitHub.answers[runsPath] = refusal(403, "Not allowed")

        withStore { assertEquals("v1.0.0", await { it.isNotEmpty() }.single().latest?.tag) }
    }

    @Test
    fun `an unfinished run is followed until it has finished`() {
        gitHub.runs(SERVER_REPO, "promote.yml", runJson(1, "Promote v1.0.0", conclusion = null, status = "waiting"))
        gitHub.waitForApproval(run = 1)

        withStore(pollInterval = 50.milliseconds) {
            awaitState(RunState.WAITING_FOR_APPROVAL)

            // GitHub sends no event which says that it's been approved.
            gitHub.waitForApproval(run = 1, waits = false)
            gitHub.runs(SERVER_REPO, "promote.yml", runJson(1, "Promote v1.0.0", conclusion = null))
            awaitState(RunState.RUNNING)

            gitHub.runs(SERVER_REPO, "promote.yml", runJson(1, "Promote v1.0.0"))
            awaitState(RunState.PASSED)

            delay(100.milliseconds)
            gitHub.requests.clear()
            delay(300.milliseconds)
            assertEquals(emptyList<String>(), gitHub.requests)
        }
    }

    @Test
    fun `only the runs of release workflows matter`() = withStore {
        await { it.isNotEmpty() }
        gitHub.requests.clear()

        runChanged(SERVER_REPO, "ci.yml")
        runChanged("nvor-labs/docs", "release.yml")
        delay(200.milliseconds)
        assertEquals(emptyList<String>(), gitHub.requests)

        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release v1.1.0", conclusion = null))
        runChanged(SERVER_REPO, "release.yml")
        awaitState(RunState.RUNNING)
    }

    private suspend fun ReleaseStore.await(condition: (List<Project>) -> Boolean) =
        withTimeout(10.seconds) { projects.first(condition) }

    private suspend fun ReleaseStore.awaitState(state: RunState) = await { projects ->
        projects.single().runs.singleOrNull()?.state == state
    }

    /** Runs [block] against a running store. */
    private fun withStore(pollInterval: Duration = 1.hours, block: suspend ReleaseStore.() -> Unit) = runBlocking {
        val store = ReleaseStore(gitHub.client(), 1.hours, coalesceDelay = 20.milliseconds, pollInterval)
        val running = launch { store.run() }
        store.block()
        running.cancelAndJoin()
    }
}
