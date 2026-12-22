package org.vorkinn.devi.releases

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ProjectRulesTest {

    private val start = Instant.parse("2026-01-02T03:00:00Z")

    @Test
    fun `the latest is the highest version published`() {
        assertEquals(
            "v1.10.0",
            server(releases = listOf("v1.9.0", "v1.10.0", "1.0.0")).toProject(emptyList()).latest?.tag,
        )
        // Not one whose release is still a draft, nor a tag which moves.
        assertEquals("v1.9.0", server(tags = listOf("v1.10.0"), releases = listOf("v1.9.0", "beta")).latestTag())
        assertEquals(null, server().latestTag())
    }

    @Test
    fun `the latest is a beta only where those are what is released`() {
        val releases = listOf("v1.1.0-beta", "v1.0.0")

        assertEquals("v1.1.0-beta", mixer(releases = releases).latestTag())
        assertEquals("v1.0.0", server(releases = releases).latestTag())
    }

    @Test
    fun `a release is of the newest commit, as each version which can follow`() {
        assertEquals(
            ReleaseAction.Available(
                commit = "head",
                commitTitle = "Add webhooks",
                next =
                    listOf(
                        NextVersion(VersionBump.PATCH, "v1.2.4"),
                        NextVersion(VersionBump.MINOR, "v1.3.0"),
                        NextVersion(VersionBump.MAJOR, "v2.0.0"),
                    ),
            ),
            server(tags = listOf("v1.2.3")).toProject(emptyList()).release,
        )
    }

    @Test
    fun `where betas are released, the next one is a beta`() {
        val release = mixer(tags = listOf("v1.2.0", "v1.2.0-beta")).toProject(emptyList()).release

        assertEquals("v1.3.0-beta", (release as ReleaseAction.Available).next[1].tag)
    }

    @Test
    fun `there's nothing to release if the newest commit has the highest version`() {
        val repository = repository(workflows = SERVER, tags = mapOf("v1.2.0" to "head", "v1.1.0" to "older"))

        assertEquals(
            ReleaseAction.Disabled("There's nothing new on main since v1.2.0"),
            repository.toProject(emptyList()).release,
        )
    }

    @Test
    fun `a project which only deploys has nothing to release or promote`() {
        val project = repository(workflows = mapOf("deploy.yml" to DEPLOY)).toProject(emptyList())

        assertEquals(null, project.release)
        assertEquals(null, project.promotion)
        assertEquals(null, project.production)
    }

    @Test
    fun `the last promotion which passed is in production, even if an older version`() {
        val runs =
            listOf(
                promotion("v1.3.0", RunState.WAITING_FOR_APPROVAL, minute = 50),
                promotion("v1.2.0", RunState.FAILED, minute = 40),
                promotion("v1.0.0", RunState.PASSED, minute = 30),
                promotion("v1.1.0", RunState.PASSED, minute = 20),
            )

        assertEquals("v1.0.0", server().toProject(runs).production)
        assertEquals(null, server().toProject(emptyList()).production)
    }

    @Test
    fun `a promotion run again counts from when it was`() {
        val runs = listOf(promotion("v1.1.0", minute = 20), promotion("v1.0.0", minute = 30))

        assertEquals("v1.0.0", server().toProject(runs).production)
    }

    @Test
    fun `where betas are promoted, the newest stable release is in production`() {
        val project = mixer(releases = listOf("v1.2.0-beta", "v1.1.0", "v1.1.0-beta", "v1.0.0"))

        assertEquals("v1.1.0", project.toProject(emptyList()).production)
    }

    @Test
    fun `the five newest stable releases can be promoted`() {
        val releases = listOf("v1.0.0", "v1.1.0", "v1.6.0", "v1.5.0-beta", "v1.2.0", "v1.3.0", "v1.4.0", "beta")

        val promotion = server(releases = releases).toProject(emptyList()).promotion

        assertEquals(listOf("v1.6.0", "v1.4.0", "v1.3.0", "v1.2.0", "v1.1.0"), promotion?.releases?.map { it.tag })
        assertEquals(true, promotion?.needsApproval)
    }

    @Test
    fun `a release still on its way can't be promoted`() {
        val repository = server(releases = listOf("v1.1.0", "v1.0.0"))

        assertEquals(listOf("v1.0.0"), repository.promotable(release("v1.1.0", RunState.RUNNING)))
        assertEquals(listOf("v1.1.0", "v1.0.0"), repository.promotable(release("v1.1.0", RunState.PASSED)))
    }

    @Test
    fun `a beta can be promoted if it's newer than every stable release`() {
        val releases = listOf("v1.3.0-beta.2", "v1.3.0-beta", "v1.2.0", "v1.2.0-beta", "v1.1.0-beta", "v1.0.0")

        val project = mixer(releases = releases).toProject(emptyList())

        // An older one, never promoted, would become the latest stable release.
        assertEquals(listOf("v1.3.0-beta.2", "v1.3.0-beta"), project.promotion?.releases?.map { it.tag })
        assertEquals(false, project.promotion?.needsApproval)
        assertEquals(listOf("v1.0.0-beta"), mixer(releases = listOf("v1.0.0-beta")).promotable())
    }

    @Test
    fun `a promotion which hasn't finished is under way`() {
        val waiting = promotion("v1.1.0", RunState.WAITING_FOR_APPROVAL, minute = 10)
        val queued = promotion("v1.2.0", RunState.QUEUED, minute = 20)
        val done = promotion("v1.3.0", RunState.PASSED, minute = 30)

        assertEquals("Promote v1.2.0", server().toProject(listOf(waiting, queued, done)).promotion?.underWay)
        assertEquals(null, server().toProject(listOf(done, release("v1.4.0", RunState.RUNNING))).promotion?.underWay)
    }

    @Test
    fun `of each workflow, the unfinished runs show and the last which finished`() {
        val runs =
            listOf(
                release("v1.5.0", RunState.RUNNING, minute = 50),
                release("v1.4.0", RunState.QUEUED, minute = 40),
                release("v1.3.0", RunState.FAILED, minute = 30),
                release("v1.2.0", RunState.PASSED, minute = 20),
                promotion("v1.2.0", RunState.PASSED, minute = 35),
                promotion("v1.1.0", RunState.PASSED, minute = 15),
            )

        assertEquals(
            listOf("Release v1.5.0", "Release v1.4.0", "Promote v1.2.0", "Release v1.3.0"),
            server().toProject(runs).runs.map { it.title },
        )
    }

    private fun Repository.latestTag() = toProject(emptyList()).latest?.tag

    private fun Repository.promotable(vararg runs: Run) = toProject(runs.toList()).promotion?.releases?.map { it.tag }

    /** As countdown-server. */
    private fun server(tags: List<String> = emptyList(), releases: List<String> = emptyList()) =
        repository(SERVER, tags.associateWith { "older" }, releases)

    /** As the-max-mix. */
    private fun mixer(tags: List<String> = emptyList(), releases: List<String> = emptyList()) =
        repository(
            mapOf("release.yml" to TAG_RELEASE, "promote.yml" to BETA_PROMOTE),
            tags.associateWith { "older" },
            releases,
        )

    private fun repository(
        workflows: Map<String, String>,
        tags: Map<String, String> = emptyMap(),
        releases: List<String> = emptyList(),
    ) =
        Repository(
            repo = SERVER_REPO,
            url = "https://github.com/$SERVER_REPO",
            branch = "main",
            commit = "head",
            commitTitle = "Add webhooks",
            workflows = workflows.map { (file, text) -> parseWorkflowFile(file, text) },
            tags = tags,
            releases = releases.map { Release(it, "https://github.com/$SERVER_REPO/releases/tag/$it", start) },
        )

    private fun release(tag: String, state: RunState, minute: Int = 0) =
        run("release.yml", "Release $tag", tag, state, minute)

    private fun promotion(tag: String, state: RunState = RunState.PASSED, minute: Int = 0) =
        run("promote.yml", "Promote $tag", tag = null, state, minute)

    private fun run(file: String, title: String, tag: String?, state: RunState, minute: Int): Run {
        val unfinished = setOf(RunState.QUEUED, RunState.RUNNING, RunState.WAITING_FOR_APPROVAL)
        val startedAt = start + minute.minutes
        return Run(
            file,
            tag,
            commit = "head",
            WorkflowRun(
                id = 1,
                workflow = title.substringBefore(' '),
                title = title,
                url = "https://github.com/$SERVER_REPO/actions/runs/1",
                state = state,
                startedAt = startedAt,
                finishedAt = if (state in unfinished) null else startedAt + 1.minutes,
            ),
        )
    }

    private companion object {
        val SERVER = mapOf("release.yml" to BUMP_RELEASE, "promote.yml" to PROMOTE)
    }
}
