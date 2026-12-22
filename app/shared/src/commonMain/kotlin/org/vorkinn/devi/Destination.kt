package org.vorkinn.devi

import org.vorkinn.devi.devices.DeviceEnvironment

/** Where in the app a phone's notification leads. */
sealed interface Destination {
    data class Containers(val environment: DeviceEnvironment) : Destination

    data object Alerts : Destination

    /** The alerts, with [choice] sent as the answer to the notification with this [id]. */
    data class Answer(val id: String, val choice: String) : Destination
}
