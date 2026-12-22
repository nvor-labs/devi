package org.vorkinn.devi.devices

import kotlinx.serialization.Serializable

/** What came of asking a tablet to check for an update. */
@Serializable
sealed interface UpdateResult {
    /** It already runs the newest version on its channel. */
    @Serializable data object UpToDate : UpdateResult

    /** It installs [version] in the background, and then offers to restart into it. */
    @Serializable data class Installing(val version: String) : UpdateResult

    /** It had installed [version] before, and offers to restart into it again. */
    @Serializable data class Installed(val version: String) : UpdateResult

    /** It checks, and installs what it finds, but didn't say in time what that is. */
    @Serializable data object Started : UpdateResult

    /** It didn't check, or there is nothing it can install. The [reason] is meant to be shown. */
    @Serializable data class Refused(val reason: String) : UpdateResult
}
