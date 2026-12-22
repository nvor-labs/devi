package org.vorkinn.devi.releases

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

private val START = Instant.parse("2026-01-02T03:04:05Z")
private val END = Instant.parse("2026-01-02T03:14:05Z")

class JobGraphTest {

    private val countdown = mapOf("release.yml" to COUNTDOWN_RELEASE, "deploy.yml" to COUNTDOWN_DEPLOY)
    private val theMaxMix = mapOf("release.yml" to MAX_MIX_RELEASE, "bundle.yml" to MAX_MIX_BUNDLE)

    private fun run(state: RunState = RunState.RUNNING) =
        Run(
            file = "release.yml",
            tag = "v1.0.0",
            commit = "head",
            shown =
                WorkflowRun(
                    id = 1,
                    workflow = "Release",
                    title = "v1.0.0",
                    url = "https://github.com/$SERVER_REPO/actions/runs/1",
                    state = state,
                    startedAt = START,
                    finishedAt = END.takeIf { state in setOf(RunState.PASSED, RunState.FAILED, RunState.SKIPPED) },
                ),
        )

    private fun job(name: String, status: String = "completed", conclusion: String? = "success") =
        GitHubJob(
            name,
            "https://github.com/jobs/$name",
            status,
            conclusion.takeIf { status == "completed" },
            startedAt = START,
            completedAt = END.takeIf { status == "completed" },
        )

    private fun graph(files: Map<String, String>, run: Run, vararg listed: GitHubJob) =
        jobGraph(run, listed.toList(), files.mapValues { (_, text) -> parseWorkflowJobs(text) })

    /** Each job's name with the names of those it needs. */
    private fun List<Job>.byName() = associate { job -> job.name to job.needs.map { this[it].name } }

    @Test
    fun `has every job there will be, before GitHub lists them`() {
        val jobs = graph(countdown, run(), job("verify-tag", "in_progress"), job("build-python", "queued"))

        assertEquals(
            mapOf(
                "verify-tag" to emptyList(),
                "build-python" to emptyList(),
                "build-image" to listOf("verify-tag", "build-python"),
                "publish-image" to listOf("build-image"),
                // It needs build-python too, which this says already.
                "release" to listOf("publish-image"),
                "deploy / deploy" to listOf("publish-image"),
            ),
            jobs.byName(),
        )
        assertEquals(listOf(RunState.RUNNING, RunState.QUEUED, null, null, null, null), jobs.map { it.state })
    }

    @Test
    fun `finds jobs by the names GitHub makes of the file's`() {
        val jobs = graph(countdown, run(), job("deploy (dev) / deploy (dev)", "in_progress"))

        assertEquals(RunState.RUNNING, jobs.single { it.name == "deploy (dev) / deploy (dev)" }.state)
        assertEquals(6, jobs.size)
    }

    @Test
    fun `counts the variants of a job as one`() {
        val listed =
            arrayOf(
                job("build renderer (linux/amd64)"),
                job("build renderer (linux/arm64)", "in_progress"),
                job("build providers (linux/amd64)", "queued"),
            )

        val job = graph(countdown, run(), *listed).single { it.name == "build-image" }

        assertEquals(RunState.RUNNING, job.state)
        assertEquals(3 to 1, job.variants to job.finishedVariants)
        assertEquals("https://github.com/jobs/build renderer (linux/arm64)", job.url)
        assertEquals(START to null, job.startedAt to job.finishedAt)
    }

    @Test
    fun `a job has failed as soon as one of its variants has`() {
        val listed =
            arrayOf(
                job("build renderer (linux/amd64)", "in_progress"),
                job("build providers (x)", conclusion = "failure"),
            )

        val job = graph(countdown, run(), *listed).single { it.name == "build-image" }

        assertEquals(RunState.FAILED, job.state)
        assertEquals("https://github.com/jobs/build providers (x)", job.url)
    }

    @Test
    fun `a job between two of its variants is running`() {
        val listed = arrayOf(job("build renderer (linux/amd64)"), job("build providers (linux/amd64)", "queued"))

        val job = graph(countdown, run(), *listed).single { it.name == "build-image" }

        assertEquals(RunState.RUNNING, job.state)
    }

    @Test
    fun `knows variants which only GitHub names`() {
        val file = "jobs: { test: { strategy: { matrix: { os: [ linux, mac ] } } }, test-more: {} }"

        val jobs = graph(mapOf("release.yml" to file), run(), job("test (linux)"), job("test (mac)"), job("test-more"))

        assertEquals(listOf("test" to 2, "test-more" to 1), jobs.map { it.name to it.variants })
    }

    @Test
    fun `puts the jobs of a called workflow in its place`() {
        val names = listOf("check", "bundle / artefacts", "wizard", "bundle / bundle", "publish")

        val jobs = graph(theMaxMix, run(RunState.PASSED), *names.map { job(it) }.toTypedArray())

        assertEquals(
            mapOf(
                "check" to emptyList(),
                "bundle / artefacts" to listOf("check"),
                "wizard" to listOf("check"),
                "bundle / bundle" to listOf("bundle / artefacts"),
                "publish" to listOf("wizard", "bundle / bundle"),
            ),
            jobs.byName(),
        )
        assertEquals(setOf(RunState.PASSED), jobs.map { it.state }.toSet())
    }

    @Test
    fun `a skipped call has none of the jobs it would have called`() {
        val listed = arrayOf(job("check"), job("bundle", conclusion = "skipped"), job("wizard", conclusion = "skipped"))

        val jobs = graph(theMaxMix, run(), *listed)

        assertEquals(listOf("check", "bundle", "wizard", "publish"), jobs.map { it.name })
        assertEquals(RunState.SKIPPED, jobs[1].state)
        // It took no time.
        assertNull(jobs[1].startedAt)
        assertNull(jobs[1].finishedAt)
    }

    @Test
    fun `calls a job whose variants were never worked out by its ID`() {
        val listed = job("""build ${'$'}{{ matrix.image }} (${'$'}{{ matrix.platform }})""", conclusion = "skipped")

        val jobs = graph(countdown, run(RunState.FAILED), listed)

        assertEquals(RunState.SKIPPED, jobs.single { it.name == "build-image" }.state)
    }

    @Test
    fun `what hasn't run once the run has finished never will`() {
        val jobs = graph(theMaxMix, run(RunState.FAILED), job("check", conclusion = "failure"))

        assertEquals(RunState.SKIPPED, jobs.single { it.name == "publish" }.state)
    }

    @Test
    fun `a job which waits for approval is approved on the run's page`() {
        val file = mapOf("release.yml" to PROMOTE)

        val waiting = graph(file, run(RunState.WAITING_FOR_APPROVAL), job("approve production", "waiting"))
        assertEquals(RunState.WAITING_FOR_APPROVAL, waiting.single { it.name == "approve production" }.state)
        assertNull(waiting.single { it.name == "approve production" }.url)

        // It waits for something else.
        val queued = graph(file, run(RunState.QUEUED), job("approve production", "waiting"))
        assertEquals(RunState.QUEUED, queued.single { it.name == "approve production" }.state)
    }

    @Test
    fun `shows the jobs GitHub lists when the file says nothing of them`() {
        val listed = arrayOf(job("build", "in_progress"), job("deploy", "queued"))

        val unreadable = listOf(emptyMap(), mapOf("release.yml" to "jobs: ["), mapOf("release.yml" to "Hello"))

        unreadable.forEach {
            assertEquals(
                mapOf("build" to emptyList(), "deploy" to emptyList<String>()),
                graph(it, run(), *listed).byName(),
            )
        }
    }

    @Test
    fun `survives a file which GitHub wouldn't take`() {
        val circle = "jobs: { a: { needs: b }, b: { needs: [ a, gone ] } }"
        val jobs = graph(mapOf("release.yml" to circle), run())
        assertEquals(setOf("a", "b"), jobs.map { it.name }.toSet())
        jobs.forEachIndexed { place, job -> assertTrue(job.needs.all { it < place }) }

        val itself = "jobs: { a: {}, again: { uses: ./.github/workflows/release.yml } }"
        assertTrue("a" in graph(mapOf("release.yml" to itself), run()).map { it.name })
    }

    @Test
    fun `a job always comes after those it needs`() {
        val file = "jobs: { last: { needs: [ middle ] }, middle: { needs: first }, first: {} }"

        val jobs = graph(mapOf("release.yml" to file), run())

        assertEquals(listOf("first", "middle", "last"), jobs.map { it.name })
        assertEquals(listOf(emptyList(), listOf(0), listOf(1)), jobs.map { it.needs })
    }

    @Test
    fun `a call to a workflow in another repository is one job until GitHub lists its own`() {
        val file = "jobs: { scan: { uses: other/repo/.github/workflows/scan.yml@v1 } }"

        assertEquals(listOf("scan"), graph(mapOf("release.yml" to file), run()).map { it.name })
    }
}
