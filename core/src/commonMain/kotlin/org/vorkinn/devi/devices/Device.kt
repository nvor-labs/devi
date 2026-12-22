package org.vorkinn.devi.devices

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** A tablet, as it last reported to countdown-server. */
@Serializable
data class Device(
    /** Twelve hex digits. A tablet which has reported to both environments has the same one in each. */
    val id: String,
    val environment: DeviceEnvironment,
    val name: String?,
    val version: String,
    /** When countdown-server got the report. */
    val receivedAt: Instant,
    /** Null if the tablet's version is too old to report it. */
    val status: DeviceStatus?,
    /** Null if the tablet's version is too old to report them. */
    val vitals: DeviceVitals?,
)
