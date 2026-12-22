package org.vorkinn.devi.releases

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** A job of a [WorkflowRun], or all variants of one which runs in several, such as for each platform. */
@Serializable
data class Job(
    /** Such as `publish`, or `bundle / artefacts` for one of a workflow which the run's own calls. */
    val name: String,
    /** Null until all it needs has finished. */
    val state: RunState?,
    /**
     * The places in the run's list of the jobs which have to finish first, all of them before its own. Those which
     * another of these needs in turn are left out.
     */
    val needs: List<Int>,
    /** Its page on GitHub, or null if the run's is the one to look at, as when it waits for approval. */
    val url: String?,
    /** Null until it has started, or if it never did. */
    val startedAt: Instant?,
    val finishedAt: Instant?,
    /** How many variants there are, or 1 if it has none or they aren't known yet. */
    val variants: Int,
    val finishedVariants: Int,
)
