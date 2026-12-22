package org.vorkinn.devi.notifications

import kotlin.time.Instant
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.ContainerStatus

/**
 * Remembers which of an environment's containers are unhealthy, to tell when another one becomes so. That isn't
 * forgotten when a container leaves the list, as its host may only have stopped reporting for a while.
 *
 * @param notify told of each container which becomes unhealthy, once for as long as it stays so. A restart starts anew.
 */
class ContainerWatcher(private val notify: (Notification) -> Unit = {}) {

    /** When each unhealthy container started, by its host and name. */
    private val unhealthy = mutableMapOf<Pair<String, String>, Instant?>()
    private var started = false

    /** Takes what a host says of a container. Until [start], it's only remembered. */
    fun seen(container: Container) {
        val id = container.host to container.name
        // Docker keeps the last health of a container which has stopped.
        if (container.status != ContainerStatus.RUNNING || container.health != ContainerHealth.UNHEALTHY) {
            unhealthy -= id
            return
        }
        val known = id in unhealthy && unhealthy[id] == container.startedAt
        unhealthy[id] = container.startedAt
        if (started && !known) notify(notification(container))
    }

    /** Whatever was unhealthy before Devi started has been seen, so what comes from now on is news. */
    fun start() {
        started = true
    }

    private fun notification(container: Container) =
        Notification(
            "Container unhealthy",
            "${container.name} on ${container.host}",
            Subject.Container(container.environment, container.host, container.name),
        )
}
