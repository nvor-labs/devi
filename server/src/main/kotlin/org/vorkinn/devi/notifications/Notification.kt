package org.vorkinn.devi.notifications

import org.vorkinn.devi.devices.DeviceEnvironment

data class Notification(val title: String, val body: String, val subject: Subject)

/** What a notification is about. The app replaces an older one about the same, and opens it when tapped. */
sealed interface Subject {
    data class PullRequest(val url: String) : Subject

    data class Container(val environment: DeviceEnvironment, val host: String, val name: String) : Subject
}
