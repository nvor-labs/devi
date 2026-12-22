package org.vorkinn.devi.releases

import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.exception.ApolloHttpException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking

class ReleaseClientTest {

    private val gitHub = FakeGitHub()

    @AfterTest fun closeServer() = gitHub.close()

    @Test
    fun `the organization's repositories are read with all that makes them projects`() = runBlocking {
        gitHub.repositories[SERVER_REPO] =
            repositoryJson(
                tags = mapOf("v1.1.0" to "newer"),
                annotatedTags = mapOf("v1.0.0" to "older"),
                releases = listOf("v1.1.0"),
                drafts = listOf("v1.2.0"),
            )

        val repository = gitHub.client().getRepositories().single()

        assertEquals(SERVER_REPO, repository.repo)
        assertEquals("https://github.com/$SERVER_REPO", repository.url)
        assertEquals("main", repository.branch)
        assertEquals("head", repository.commit)
        assertEquals("Add webhooks", repository.commitTitle)
        assertEquals(listOf("release.yml", "promote.yml"), repository.workflows.map { it.file })
        assertEquals(mapOf("v1.1.0" to "newer", "v1.0.0" to "older"), repository.tags)
        assertEquals(
            listOf(
                Release(
                    "v1.1.0",
                    "https://github.com/$SERVER_REPO/releases/tag/v1.1.0",
                    Instant.parse("2026-01-02T03:04:05Z"),
                )
            ),
            repository.releases,
        )
    }

    @Test
    fun `repositories without commits or release workflows are left out`() = runBlocking {
        gitHub.repositories["nvor-labs/empty"] = repositoryJson("nvor-labs/empty", head = null, workflows = emptyMap())
        gitHub.repositories["nvor-labs/docs"] = repositoryJson("nvor-labs/docs", workflows = emptyMap())
        gitHub.repositories["nvor-labs/lib"] =
            repositoryJson("nvor-labs/lib", workflows = mapOf("ci.yml" to "name: CI\non: push\n"))

        assertEquals(emptyList(), gitHub.client().getRepositories())
    }

    @Test
    fun `one repository can be read by itself`() = runBlocking {
        gitHub.repositories[SERVER_REPO] = repositoryJson()

        assertEquals(SERVER_REPO, gitHub.client().getRepository(SERVER_REPO)?.repo)
        assertEquals(null, gitHub.client().getRepository("nvor-labs/gone"))
    }

    @Test
    fun `another owner's repository isn't even asked for`() = runBlocking {
        gitHub.repositories["someone/devi"] = repositoryJson("someone/devi")

        assertEquals(null, gitHub.client().getRepository("someone/devi"))
        assertEquals(emptyList<String>(), gitHub.requests)
    }

    @Test
    fun `runs are read in Devi's words`() = runBlocking {
        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Add webhooks"))

        val run = runs().single()

        assertEquals("release.yml", run.file)
        assertEquals(null, run.tag)
        assertEquals(
            WorkflowRun(
                id = 1,
                workflow = "Release",
                title = "Add webhooks",
                url = "https://github.com/$SERVER_REPO/actions/runs/1",
                state = RunState.PASSED,
                startedAt = Instant.parse("2026-01-02T03:04:05Z"),
                finishedAt = Instant.parse("2026-01-02T03:14:05Z"),
            ),
            run.shown,
        )
    }

    @Test
    fun `a run which a tag started is of that version`() = runBlocking {
        gitHub.repositories[SERVER_REPO] = repositoryJson(tags = mapOf("v1.1.0" to "older"))
        // GitHub's title is the subject of the tagged commit.
        val tagged = runJson(2, "Merge pull request #56 from nvor-labs/webhooks", branch = "v1.1.0")
        // One by hand can be of any version, whichever it runs on.
        val byHand = runJson(1, "Promote v1.0.0", branch = "v1.1.0", event = "workflow_dispatch")
        gitHub.runs(SERVER_REPO, "release.yml", tagged, byHand)

        assertEquals(listOf("v1.1.0" to "v1.1.0", null to "Promote v1.0.0"), runs().map { it.tag to it.shown.title })
    }

    @Test
    fun `an unfinished run has no end`() = runBlocking {
        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Add webhooks", conclusion = null))

        assertEquals(null, runs().single().shown.finishedAt)
    }

    @Test
    fun `every state GitHub has is one of Devi's`() = runBlocking {
        val states =
            mapOf(
                ("queued" to null) to RunState.QUEUED,
                ("requested" to null) to RunState.QUEUED,
                ("pending" to null) to RunState.QUEUED,
                ("in_progress" to null) to RunState.RUNNING,
                ("completed" to "success") to RunState.PASSED,
                ("completed" to "neutral") to RunState.PASSED,
                ("completed" to "failure") to RunState.FAILED,
                ("completed" to "timed_out") to RunState.FAILED,
                ("completed" to "startup_failure") to RunState.FAILED,
                ("completed" to "cancelled") to RunState.CANCELLED,
                ("completed" to "skipped") to RunState.SKIPPED,
            )

        states.forEach { (gitHubs, devis) ->
            val (status, conclusion) = gitHubs
            gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release", conclusion = conclusion, status = status))
            assertEquals(devis, runs().single().shown.state, "$status $conclusion")
        }
    }

    @Test
    fun `a run waits for approval if GitHub has something to approve`() = runBlocking {
        gitHub.waitForApproval(run = 1)
        // One job can wait while another runs.
        gitHub.waitForApproval(run = 2)
        gitHub.runs(
            SERVER_REPO,
            "promote.yml",
            runJson(3, "Promote v1.3.0", conclusion = null, status = "waiting"),
            runJson(2, "Promote v1.2.0", conclusion = null, status = "in_progress"),
            runJson(1, "Promote v1.1.0", conclusion = null, status = "waiting"),
        )

        assertEquals(
            // GitHub also calls a run waiting which has yet to get a runner.
            listOf(RunState.QUEUED, RunState.WAITING_FOR_APPROVAL, RunState.WAITING_FOR_APPROVAL),
            runs().map { it.shown.state },
        )
    }

    @Test
    fun `the last promotion which passed is looked for further back than the others`() = runBlocking {
        val failed = List(5) { runJson(10L - it, "Promote v1.3.0", conclusion = "failure") }
        val passed = runJson(1, "Promote v1.2.0")
        gitHub.runs(SERVER_REPO, "promote.yml", *failed.toTypedArray(), passed)
        gitHub.runs(SERVER_REPO, "release.yml", *failed.toTypedArray(), passed)

        assertEquals(
            listOf("release.yml" to 5, "promote.yml" to 6),
            runs().groupingBy { it.file }.eachCount().toList(),
        )
    }

    @Test
    fun `a run's jobs go by its workflow as of its commit`() = runBlocking {
        gitHub.file(SERVER_REPO, "release.yml", MAX_MIX_RELEASE)
        gitHub.file(SERVER_REPO, "bundle.yml", MAX_MIX_BUNDLE)
        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release", conclusion = null))
        gitHub.jobs(run = 1, jobJson("check"), jobJson("bundle / artefacts", conclusion = null))

        val jobs = jobs(gitHub.client())

        assertEquals(
            listOf("check", "bundle / artefacts", "wizard", "bundle / bundle", "publish"),
            jobs.map { it.name },
        )
        val folder = "GET /repos/$SERVER_REPO/contents/.github/workflows"
        assertEquals(
            listOf("$folder/release.yml?ref=sha-1", "$folder/bundle.yml?ref=sha-1"),
            gitHub.requests.filter { "/contents/" in it },
        )
    }

    @Test
    fun `what can't change is read only once`() = runBlocking {
        gitHub.file(SERVER_REPO, "release.yml", "jobs: { check: {} }")
        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release", conclusion = null))
        val client = gitHub.client()
        fun reads(of: String) = gitHub.requests.count { of in it }

        repeat(2) { jobs(client) }
        assertEquals(1 to 2, reads("/contents/") to reads("/jobs"))

        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release"))
        repeat(2) { jobs(client) }
        assertEquals(1 to 3, reads("/contents/") to reads("/jobs"))

        // Someone has run it again.
        gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "Release", finishedAt = "2026-01-02T05:00:00Z"))
        jobs(client)
        assertEquals(4, reads("/jobs"))
    }

    private suspend fun jobs(client: ReleaseClient): List<Job> {
        gitHub.repositories.putIfAbsent(SERVER_REPO, repositoryJson())
        val repository = client.getRepositories().single()
        return client.getJobs(repository, client.getRuns(repository).single())
    }

    @Test
    fun `a release is of the commit it was asked for`() = runBlocking {
        gitHub.client().publishRelease(SERVER_REPO, "v1.2.0", commit = "head", beta = false)

        assertEquals(
            listOf(
                """POST /repos/$SERVER_REPO/releases """ +
                    """{"tag_name":"v1.2.0","target_commitish":"head","generate_release_notes":true}"""
            ),
            gitHub.writes,
        )
    }

    @Test
    fun `a beta never becomes the latest release`() = runBlocking {
        gitHub.client().publishRelease(SERVER_REPO, "v1.2.0-beta", commit = "head", beta = true)

        assertEquals(
            listOf(
                """POST /repos/$SERVER_REPO/releases {"tag_name":"v1.2.0-beta","target_commitish":"head",""" +
                    """"generate_release_notes":true,"prerelease":true,"make_latest":"false"}"""
            ),
            gitHub.writes,
        )
    }

    @Test
    fun `a promotion is told the version by the name its workflow has for it`() = runBlocking {
        gitHub.repositories[SERVER_REPO] = repositoryJson()
        val repository = gitHub.client().getRepositories().single()

        gitHub.client().startPromotion(repository, checkNotNull(repository.promoteWorkflow), "v1.2.0")

        assertEquals(
            listOf(
                """POST /repos/$SERVER_REPO/actions/workflows/promote.yml/dispatches """ +
                    """{"ref":"main","inputs":{"tag":"v1.2.0"}}"""
            ),
            gitHub.writes,
        )
    }

    @Test
    fun `failures are thrown`() = runBlocking {
        gitHub.repositories[SERVER_REPO] = repositoryJson()
        gitHub.answers["GET /repos/$SERVER_REPO/actions/workflows/release.yml/runs"] = refusal(403, "Not allowed")
        assertEquals(403, assertFailsWith<ApolloHttpException> { runs() }.statusCode)

        gitHub.answers["POST /graphql"] = refusal(500, "Oops")
        assertFailsWith<ApolloException> { gitHub.client().getRepositories() }
        assertFailsWith<ApolloException> { gitHub.client().getRepository(SERVER_REPO) }
        Unit
    }

    private suspend fun runs(): List<Run> {
        gitHub.repositories.putIfAbsent(SERVER_REPO, repositoryJson())
        return gitHub.client().run { getRuns(getRepositories().single()) }
    }
}
