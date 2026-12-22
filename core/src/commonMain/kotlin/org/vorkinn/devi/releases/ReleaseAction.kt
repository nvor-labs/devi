package org.vorkinn.devi.releases

import kotlinx.serialization.Serializable

/** What can be done with a project's release button, as the server last saw the project. */
@Serializable
sealed interface ReleaseAction {
    @Serializable
    data class Available(
        /** The commit at the head of the default branch, which is what is released. */
        val commit: String,
        /** The first line of its message. */
        val commitTitle: String,
        /** One for each [VersionBump]. */
        val next: List<NextVersion>,
    ) : ReleaseAction

    @Serializable data class Disabled(val reason: String) : ReleaseAction
}

@Serializable data class NextVersion(val bump: VersionBump, val tag: String)

/** Which part of the version goes up. */
enum class VersionBump {
    PATCH,
    MINOR,
    MAJOR,
}
