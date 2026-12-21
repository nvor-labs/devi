package org.vorkinn.devi.github

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class PullRequest(
    val number: Int,
    val title: String,
    val url: String,
    val author: String?,
    val state: PullRequestState,
    val baseRefName: String,
    val headRefName: String,
    val statusCheckRollupState: PullRequestCheckState?,
    val mergeableState: PullRequestMergeableState,
    val autoMergeRequestEnabledAt: Instant?,
    val viewerCanEnableAutoMerge: Boolean,
    val updatedAt: Instant,
)
