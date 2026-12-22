package org.vorkinn.devi.containers

import kotlinx.serialization.Serializable

/** What came of asking for a container to be restarted. */
@Serializable
sealed interface RestartResult {
    /** Docker has started it again. Whether it stays up is for its next report to say. */
    @Serializable data object Restarted : RestartResult

    /** It wasn't restarted, or the host didn't say that it was. The [reason] is meant to be shown. */
    @Serializable data class Refused(val reason: String) : RestartResult
}
