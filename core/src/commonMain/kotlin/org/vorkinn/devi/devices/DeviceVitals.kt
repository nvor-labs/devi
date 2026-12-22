package org.vorkinn.devi.devices

import kotlinx.serialization.Serializable

/** How a tablet's hardware is doing. Each is null if the tablet couldn't read it. */
@Serializable
data class DeviceVitals(
    val cpuTempC: Double?,
    /** Whether the CPU is being slowed down right now. */
    val throttled: Boolean?,
    /** Whether the power supply is too weak right now. */
    val underVoltage: Boolean?,
    val uptimeS: Long?,
    val diskFreeMb: Long?,
    val memoryAvailableMb: Long?,
    val wifiRssiDbm: Int?,
)
