package org.vorkinn.devi.devices

enum class DeviceTailscale {
    OFF,
    NOT_JOINED,
    WAITING,
    JOINED,
    /** The tablet can't tell, or this version of Devi doesn't know what it says. */
    UNKNOWN,
}
