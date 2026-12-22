package org.vorkinn.devi

import org.vorkinn.devi.devices.DeviceEnvironment

/** Where in the app a phone's notification leads. */
sealed interface Destination {
    data class Containers(val environment: DeviceEnvironment) : Destination

    data object Alerts : Destination
}
