package org.vorkinn.devi.releases

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** One run of a release workflow. */
@Serializable
data class WorkflowRun(
    val id: Long,
    /** The workflow's name, such as `Promote`. */
    val workflow: String,
    /** The tag which started the run, or else GitHub's title for it, such as `Promote v1.2.3` or a commit's subject. */
    val title: String,
    /** The run's page on GitHub, which is also where it's approved. */
    val url: String,
    val state: RunState,
    val startedAt: Instant,
    /** Null until it has finished. */
    val finishedAt: Instant?,
)

enum class RunState {
    QUEUED,
    RUNNING,
    /** For someone to approve it on GitHub. */
    WAITING_FOR_APPROVAL,
    PASSED,
    FAILED,
    CANCELLED,
    /** It had nothing to do. */
    SKIPPED,
}
