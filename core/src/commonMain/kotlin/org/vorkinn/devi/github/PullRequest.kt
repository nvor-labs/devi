package org.vorkinn.devi.github

import kotlin.time.Instant
import kotlinx.serialization.Serializable

@Serializable
data class PullRequest(
    /** GitHub's node ID, which stays the same for as long as the pull request exists. */
    val id: String,
    /** The repository's owner and name, such as `nvor-labs/devi`. */
    val repo: String,
    val number: Int,
    val title: String,
    val url: String,
    val author: String?,
    val state: PullRequestState,
    val baseRefName: String,
    val headRefName: String,
    /** The commit at the head of the branch. */
    val headRefOid: String,
    val statusCheckRollupState: PullRequestCheckState?,
    val mergeableState: PullRequestMergeableState,
    val mergeStateStatus: PullRequestMergeStateStatus,
    val autoMergeRequestEnabledAt: Instant?,
    val viewerCanEnableAutoMerge: Boolean,
    /** Worked out by the server, so every client offers the same. */
    val mergeAction: MergeAction,
    val updatedAt: Instant,
)
