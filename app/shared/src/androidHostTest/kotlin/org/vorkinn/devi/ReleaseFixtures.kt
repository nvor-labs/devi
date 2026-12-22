package org.vorkinn.devi

import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.NextVersion
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.Promotion
import org.vorkinn.devi.releases.Release
import org.vorkinn.devi.releases.ReleaseAction
import org.vorkinn.devi.releases.RunState
import org.vorkinn.devi.releases.VersionBump
import org.vorkinn.devi.releases.WorkflowRun

const val COMMIT = "0123456789abcdef0123456789abcdef01234567"

/** What can be released after v1.43.0. */
val AVAILABLE =
    ReleaseAction.Available(
        commit = COMMIT,
        commitTitle = "Add webhooks",
        next =
            listOf(
                NextVersion(VersionBump.PATCH, "v1.43.1"),
                NextVersion(VersionBump.MINOR, "v1.44.0"),
                NextVersion(VersionBump.MAJOR, "v2.0.0"),
            ),
    )

/** A project of which nothing can be started, as it is without the arguments that say otherwise. */
fun project(
    name: String = "countdown-server",
    latest: Release? = null,
    production: String? = null,
    release: ReleaseAction? = null,
    promotion: Promotion? = null,
    runs: List<WorkflowRun> = emptyList(),
) = Project("nvor-labs/$name", "https://github.com/nvor-labs/$name", latest, production, release, promotion, runs)

/** A version published [age] before [START]. */
fun version(tag: String, age: Duration = 2.hours) =
    Release(tag, "https://github.com/nvor-labs/countdown-server/releases/tag/$tag", START - age)

fun promotion(vararg releases: Release, needsApproval: Boolean = true, underWay: String? = null) =
    Promotion(releases.toList(), needsApproval, underWay)

/** A run which started [age] before [START], and finished a minute after that unless its [state] says otherwise. */
fun workflowRun(
    workflow: String = "Release",
    title: String = "$workflow v1.43.0",
    state: RunState = RunState.PASSED,
    age: Duration = 2.hours,
    id: Long = 1,
): WorkflowRun {
    val unfinished = state in setOf(RunState.QUEUED, RunState.RUNNING, RunState.WAITING_FOR_APPROVAL)
    return WorkflowRun(
        id,
        workflow,
        title,
        url = "https://github.com/nvor-labs/countdown-server/actions/runs/$id",
        state,
        startedAt = START - age,
        finishedAt = if (unfinished) null else START - age + 1.minutes,
    )
}

/** For what shows buttons which a test doesn't use. */
fun noStarts() =
    Starts(
        CoroutineScope(EmptyCoroutineContext),
        release = { _, _, _ -> error("No release expected") },
        promote = { _, _ -> error("No promotion expected") },
    )

/** @param took how long it took, or null if it's still at it after five minutes */
internal fun job(
    name: String,
    state: RunState? = RunState.PASSED,
    needs: List<Int> = emptyList(),
    took: Duration? = 1.minutes,
    url: String? = "https://github.com/jobs/$name",
) =
    Job(
        name = name,
        state = state,
        needs = needs,
        url = url,
        startedAt = START - 5.minutes,
        finishedAt = took?.let { START - 5.minutes + it },
        variants = 1,
        finishedVariants = if (took == null) 0 else 1,
    )
