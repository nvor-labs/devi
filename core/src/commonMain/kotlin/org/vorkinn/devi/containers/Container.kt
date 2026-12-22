package org.vorkinn.devi.containers

import kotlin.time.Instant
import kotlinx.serialization.Serializable
import org.vorkinn.devi.devices.DeviceEnvironment

/** A container on a host which runs countdown-server, whichever project it belongs to. */
@Serializable
data class Container(
    /** The Docker host's own name. */
    val host: String,
    /** Unique on its [host]. */
    val name: String,
    /** The countdown-server which runs on the same host. */
    val environment: DeviceEnvironment,
    /** Its Compose project, or null if Compose didn't start it. */
    val project: String?,
    val status: ContainerStatus,
    /** What it last exited with. 0 if it's running or never has. */
    val exitCode: Int,
    /** Null without a healthcheck. Docker keeps the last one when the container stops. */
    val health: ContainerHealth?,
    /** When it last started, or null if it never has. */
    val startedAt: Instant?,
    /** When it last stopped, or null if it never has. */
    val finishedAt: Instant?,
    /** When the host looked. */
    val reportedAt: Instant,
)
