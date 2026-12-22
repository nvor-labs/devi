package org.vorkinn.devi

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.ContainerStatus

/** Hosts report each minute, and the server drops what is this old, unless it has lost the connection to the host. */
private val OUTDATED_AFTER = 5.minutes

/**
 * Whether it's unhealthy, or stopped with an error. The health only counts while it runs, as Docker keeps the last one
 * after that.
 */
internal val Container.needsALook
    get() =
        when (status) {
            ContainerStatus.RUNNING -> health == ContainerHealth.UNHEALTHY
            ContainerStatus.EXITED,
            ContainerStatus.RESTARTING,
            ContainerStatus.DEAD -> exitCode != 0
            else -> false
        }

internal fun Container.isOutdated(now: Instant) = now - reportedAt >= OUTDATED_AFTER

/** How long it has been running, or when it stopped. Null if it never started. */
internal fun Container.since(now: Instant): String? =
    when (status) {
        ContainerStatus.RUNNING,
        ContainerStatus.PAUSED -> startedAt?.let { "up ${(now - it).coerceAtLeast(Duration.ZERO).inWords()}" }
        else -> finishedAt?.let { "stopped ${it.age(now)}" }
    }

/** The status, with the exit code of a container which has stopped, as `docker ps` has it. */
internal fun Container.statusInWords() =
    when (status) {
        ContainerStatus.CREATED -> "Created"
        ContainerStatus.RUNNING -> "Running"
        ContainerStatus.PAUSED -> "Paused"
        ContainerStatus.RESTARTING -> "Restarting ($exitCode)"
        ContainerStatus.REMOVING -> "Being removed"
        ContainerStatus.EXITED -> "Exited ($exitCode)"
        ContainerStatus.DEAD -> "Dead ($exitCode)"
        ContainerStatus.UNKNOWN -> "Status unknown"
    }

internal fun ContainerHealth.inWords() =
    when (this) {
        ContainerHealth.STARTING -> "Starting"
        ContainerHealth.HEALTHY -> "Healthy"
        ContainerHealth.UNHEALTHY -> "Unhealthy"
        ContainerHealth.UNKNOWN -> "Health unknown"
    }
