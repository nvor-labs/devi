package org.vorkinn.devi.devices

/** The countdown-server a tablet reports to. */
enum class DeviceEnvironment {
    /** countdown.run */
    PRODUCTION,
    /** countdown.build */
    DEV,
}
