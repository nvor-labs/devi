package org.vorkinn.devi.releases

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** A repository with workflows which release, promote or deploy it. */
@Serializable
data class Project(
    /** The repository's owner and name, such as `nvor-labs/devi`. */
    val repo: String,
    val url: String,
    /** The newest version, which is a beta if the project releases those first. Null if it has none. */
    val latest: Release?,
    /** The version in production, or null if that isn't known or the project has no promotions. */
    val production: String?,
    /** Whether a release can be made, or null if a release isn't what starts the project's workflows. */
    val release: ReleaseAction?,
    /** Null if the project has no promotions. */
    val promotion: Promotion?,
    /** Of each release workflow, the runs which haven't finished and the last one which has. The newest come first. */
    val runs: List<WorkflowRun>,
)

/** A version published on GitHub. */
@Serializable data class Release(val tag: String, val url: String, val publishedAt: Instant)

/** What can be promoted to production. */
@Serializable
data class Promotion(
    /** The newest first. It can include the one in production, and older ones to go back to. */
    val releases: List<Release>,
    /** Whether someone has to approve it on GitHub once it has started. */
    val needsApproval: Boolean,
    /** The [WorkflowRun.title] of a promotion which hasn't finished, and which the next one waits for. */
    val underWay: String?,
)
