package org.vorkinn.devi.notifications

import kotlinx.serialization.Serializable
import org.vorkinn.devi.devices.DeviceEnvironment

@Serializable data class Notification(val title: String, val body: String, val subject: Subject)

/** What a notification is about, which the app opens when it's tapped. */
@Serializable
sealed interface Subject {
    /** The app replaces an older one about the same. */
    @Serializable data class PullRequest(val url: String) : Subject

    /** The app replaces an older one about the same. */
    @Serializable data class Container(val environment: DeviceEnvironment, val host: String, val name: String) : Subject

    /** Whatever another app wanted to say. Each is news of its own. */
    @Serializable
    data class Sender(
        val name: String,
        /** Always https://, or null if there's nothing to open. */
        val link: String?,
    ) : Subject
}
