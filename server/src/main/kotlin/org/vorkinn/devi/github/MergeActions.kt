package org.vorkinn.devi.github

import org.vorkinn.devi.github.graphql.fragment.PullRequestFields
import org.vorkinn.devi.github.graphql.type.MergeStateStatus
import org.vorkinn.devi.github.graphql.type.MergeableState
import org.vorkinn.devi.github.graphql.type.PullRequestState as ApolloPullRequestState
import org.vorkinn.devi.github.graphql.type.StatusState

/**
 * What to offer for a pull request GitHub describes this way. A merge is only offered where it's known to be allowed.
 */
internal fun PullRequestFields.mergeAction(): MergeAction =
    blocker()?.let(MergeAction::Disabled)
        ?: when (mergeStateStatus) {
            MergeStateStatus.CLEAN -> MergeAction.Merge
            MergeStateStatus.BLOCKED,
            MergeStateStatus.UNSTABLE -> whenNotYetClean()
            MergeStateStatus.BEHIND -> MergeAction.Disabled("It's behind $baseRefName")
            MergeStateStatus.HAS_HOOKS ->
                MergeAction.Disabled("The repository has pre-receive hooks, so merge it on GitHub")
            else -> MergeAction.Disabled("GitHub is still working out whether it can be merged")
        }

/** Why it can't be merged whatever its merge state status, or null if that has the say. */
@Suppress("DEPRECATION") // DRAFT is deprecated, but GitHub can still send it.
private fun PullRequestFields.blocker(): String? =
    when {
        state == ApolloPullRequestState.MERGED -> "It's already merged"
        state == ApolloPullRequestState.CLOSED -> "It's closed"
        autoMergeRequest != null -> "Merges when green"
        isDraft || mergeStateStatus == MergeStateStatus.DRAFT -> "It's a draft"
        mergeStateStatus == MergeStateStatus.DIRTY || mergeable == MergeableState.CONFLICTING ->
            "It conflicts with $baseRefName"
        statusCheckRollup?.state == StatusState.FAILURE || statusCheckRollup?.state == StatusState.ERROR ->
            "Checks are failing"
        else -> null
    }

private fun PullRequestFields.whenNotYetClean(): MergeAction {
    val checksRunning =
        statusCheckRollup?.state == StatusState.PENDING || statusCheckRollup?.state == StatusState.EXPECTED
    return when {
        checksRunning && viewerCanEnableAutoMerge -> MergeAction.MergeWhenGreen
        checksRunning -> MergeAction.Disabled("Checks are still running")
        mergeStateStatus == MergeStateStatus.UNSTABLE -> MergeAction.Disabled("Not every check has passed")
        else ->
            MergeAction.Disabled(
                "The rules of $baseRefName don't allow it yet, such as a required review or an open conversation"
            )
    }
}
