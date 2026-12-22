package org.vorkinn.devi.github

import kotlinx.serialization.Serializable

/** What can be done with a pull request's merge button, as the server last saw the pull request. */
@Serializable
sealed interface MergeAction {
    @Serializable data object Merge : MergeAction

    /** Turn on auto-merge, so GitHub merges it once the checks still running have passed. */
    @Serializable data object MergeWhenGreen : MergeAction

    @Serializable data class Disabled(val reason: String) : MergeAction
}
