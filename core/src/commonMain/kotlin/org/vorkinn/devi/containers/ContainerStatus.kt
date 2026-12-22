package org.vorkinn.devi.containers

/** Docker's word for what a container is doing. */
enum class ContainerStatus {
    CREATED,
    RUNNING,
    PAUSED,
    /** Between an exit and the start which Docker's restart policy makes after it. */
    RESTARTING,
    REMOVING,
    EXITED,
    /** Docker couldn't remove it. */
    DEAD,
    /** One this version doesn't know. */
    UNKNOWN,
}
