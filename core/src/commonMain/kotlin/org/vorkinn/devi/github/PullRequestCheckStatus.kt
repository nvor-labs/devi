package org.vorkinn.devi.github

/** How one check stands, whether GitHub reports it as a check run or as a commit status. */
enum class PullRequestCheckStatus {
    /** Waiting to run, or running. */
    PENDING,
    SUCCESS,
    FAILURE,
    /** Neither passed nor failed, such as a skipped job. */
    NEUTRAL,
}
