package org.vorkinn.devi.releases

import com.apollographql.mockserver.MockResponse
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking

class ReleaseServiceImplTest {

    private val gitHub = FakeGitHub()
    private val refreshed = mutableListOf<String>()
    private val releases = "POST /repos/$SERVER_REPO/releases"
    private val dispatches = "POST /repos/$SERVER_REPO/actions/workflows/promote.yml/dispatches"

    init {
        gitHub.repositories[SERVER_REPO] = repositoryJson(tags = mapOf("v1.1.0" to "newer", "v1.0.0" to "older"))
        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release v1.1.0", branch = "v1.1.0"))
    }

    @AfterTest fun closeServer() = gitHub.close()

    @Test
    fun `a release is made, and the project read again`() {
        assertEquals(StartResult.Started, release("v1.2.0"))

        assertContains(gitHub.writes.single(), """"tag_name":"v1.2.0","target_commitish":"head"""")
        assertEquals(listOf(SERVER_REPO), refreshed)
    }

    @Test
    fun `a beta is made where those are what is released`() {
        gitHub.repositories[SERVER_REPO] =
            repositoryJson(
                workflows = mapOf("release.yml" to TAG_RELEASE, "promote.yml" to BETA_PROMOTE),
                tags = mapOf("v1.1.0" to "newer"),
            )

        assertEquals(StartResult.Started, release("v1.2.0-beta"))
        assertContains(gitHub.writes.single(), """"make_latest":"false"""")
        assertIs<StartResult.Refused>(release("v1.2.0"))
    }

    @Test
    fun `a version which isn't next any more isn't released`() {
        assertRefused("v1.1.0 isn't next any more, so check what is", release("v1.1.0"))
        assertRefused("v9.0.0 isn't next any more, so check what is", release("v9.0.0"))
    }

    @Test
    fun `commits pushed since aren't released unseen`() =
        assertRefused(
            "Commits have been pushed since you looked, so check them first",
            release("v1.2.0", commit = "older"),
        )

    @Test
    fun `nothing new isn't released`() {
        gitHub.repositories[SERVER_REPO] = repositoryJson(tags = mapOf("v1.1.0" to "head"))

        assertRefused("There's nothing new on main since v1.1.0", release("v1.2.0"))
    }

    @Test
    fun `a project which only deploys is neither released nor promoted`() {
        gitHub.repositories[SERVER_REPO] = repositoryJson(workflows = mapOf("deploy.yml" to DEPLOY))

        assertRefused("$SERVER_REPO has no such workflow", release("v1.2.0"))
        assertRefused("$SERVER_REPO has no such workflow", promote("v1.1.0"))
    }

    @Test
    fun `a repository which isn't a project is refused`() {
        gitHub.repositories.clear()

        assertRefused("$SERVER_REPO has no such workflow", release("v1.2.0"))
        assertRefused("$SERVER_REPO has no such workflow", promote("v1.1.0"))
    }

    @Test
    fun `a promotion is started, and the project read again`() {
        assertEquals(StartResult.Started, promote("v1.0.0"))

        assertContains(gitHub.writes.single(), """{"ref":"main","inputs":{"tag":"v1.0.0"}}""")
        assertEquals(listOf(SERVER_REPO), refreshed)
    }

    @Test
    fun `what isn't offered isn't promoted`() {
        assertRefused("v1.2.0 can't be promoted, so check what can", promote("v1.2.0"))

        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release v1.1.0", branch = "v1.1.0", conclusion = null))
        assertRefused("v1.1.0 can't be promoted, so check what can", promote("v1.1.0"))
    }

    @Test
    fun `nothing is started if the project can't be read`() {
        gitHub.answers["GET /repos/$SERVER_REPO/actions/workflows/release.yml/runs"] = refusal(500, "Oops")
        assertRefused("Couldn't read the project from GitHub", promote("v1.1.0"))

        gitHub.answers["POST /graphql"] = refusal(500, "Oops")
        assertRefused("Couldn't read the project from GitHub", promote("v1.1.0"))
        assertRefused("Couldn't read the project from GitHub", release("v1.2.0"))
    }

    @Test
    fun `a missing permission is named`() {
        gitHub.answers[releases] = refusal(403, "Resource not accessible by integration")
        gitHub.answers[dispatches] = refusal(403, "Resource not accessible by integration")

        assertEquals(
            StartResult.Refused("GitHub didn't allow it. Devi's GitHub App needs write access to Contents."),
            release("v1.2.0"),
        )
        assertEquals(
            StartResult.Refused("GitHub didn't allow it. Devi's GitHub App needs write access to Actions."),
            promote("v1.1.0"),
        )
    }

    @Test
    fun `any other refusal is in GitHub's words`() {
        gitHub.answers[dispatches] = refusal(422, "Workflow is disabled")

        assertContains(assertIs<StartResult.Refused>(promote("v1.1.0")).reason, "Workflow is disabled")

        // Which has the same status as a missing permission.
        gitHub.answers[dispatches] = refusal(403, "You have exceeded a secondary rate limit")
        assertContains(assertIs<StartResult.Refused>(promote("v1.1.0")).reason, "secondary rate limit")
    }

    @Test
    fun `what may have gone through isn't sent again`() {
        val notConfirmed = StartResult.Refused("GitHub didn't confirm it, so check there before trying again")

        gitHub.answers[releases] = refusal(502, "Bad gateway")
        assertEquals(notConfirmed, release("v1.2.0"))
        assertEquals(1, gitHub.writes.size)

        // Without a length or an end to its body, the answer never comes.
        gitHub.answers[dispatches] = MockResponse.Builder().statusCode(200).build()
        assertEquals(notConfirmed, promote("v1.1.0", timeout = 2.seconds))
        assertEquals(2, gitHub.writes.size)
        assertEquals(listOf(SERVER_REPO, SERVER_REPO), refreshed)
    }

    private fun assertRefused(reason: String, result: StartResult) {
        assertEquals(StartResult.Refused(reason), result)
        assertEquals(emptyList(), gitHub.writes)
    }

    private fun release(tag: String, commit: String = "head") = runBlocking {
        service().release(SERVER_REPO, tag, commit)
    }

    /** @param timeout how long GitHub has for each answer, long enough by default for a busy machine */
    private fun promote(tag: String, timeout: Duration = 10.seconds) = runBlocking {
        service(timeout).promote(SERVER_REPO, tag)
    }

    private suspend fun service(timeout: Duration = 10.seconds) =
        ReleaseServiceImpl(emptyFlow(), emptyFlow(), gitHub.client(timeout), refresh = { refreshed += it })
}
