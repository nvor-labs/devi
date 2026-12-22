package org.vorkinn.devi.github

import kotlinx.serialization.Serializable

/** A pull request with what only its own screen shows. */
@Serializable
data class PullRequestDetail(
    val pullRequest: PullRequest,
    /** The description, as the Markdown its author wrote. */
    val body: String,
    val additions: Int,
    val deletions: Int,
    val changedFiles: Int,
    /** The check runs and commit statuses on the head commit, the first 50 of them. */
    val checks: List<PullRequestCheck>,
)

@Serializable
data class PullRequestCheck(
    val name: String,
    val status: PullRequestCheckStatus,
    /** Where the check's own page is, if it has one. */
    val url: String?,
)
