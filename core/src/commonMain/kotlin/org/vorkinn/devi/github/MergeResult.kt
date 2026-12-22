package org.vorkinn.devi.github

import kotlinx.serialization.Serializable

/** What came of asking for a pull request to be merged. */
@Serializable
sealed interface MergeResult {
    @Serializable data object Merged : MergeResult

    @Serializable data object AutoMergeEnabled : MergeResult

    /** Nothing was done, or GitHub didn't say that it was. The [reason] is meant to be shown. */
    @Serializable data class Refused(val reason: String) : MergeResult
}
