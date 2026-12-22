package org.vorkinn.devi.releases

import kotlinx.serialization.Serializable

/** What came of asking for a release or a promotion. */
@Serializable
sealed interface StartResult {
    /** GitHub has taken it. Its run joins the project's [Project.runs] once there is one. */
    @Serializable data object Started : StartResult

    /** Nothing was started, or GitHub didn't say that it was. The [reason] is meant to be shown. */
    @Serializable data class Refused(val reason: String) : StartResult
}
