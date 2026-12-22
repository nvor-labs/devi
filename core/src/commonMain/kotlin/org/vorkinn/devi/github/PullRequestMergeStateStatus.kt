package org.vorkinn.devi.github

/** GitHub's summary of why a pull request can or can't be merged, after its `MergeStateStatus`. */
enum class PullRequestMergeStateStatus {
    BEHIND,
    BLOCKED,
    CLEAN,
    DIRTY,
    DRAFT,
    HAS_HOOKS,
    UNKNOWN,
    UNSTABLE,
}
