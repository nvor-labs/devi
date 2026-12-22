package org.vorkinn.devi.containers

/** What a container's healthcheck says. */
enum class ContainerHealth {
    /** It hasn't passed yet, and may still. */
    STARTING,
    HEALTHY,
    UNHEALTHY,
    /** One this version doesn't know. */
    UNKNOWN,
}
