package org.vorkinn.devi.containers

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc
import org.vorkinn.devi.devices.DeviceEnvironment

@Rpc
interface ContainerService {
    /** The containers on every environment's host the server follows, as they are now and then on each change. */
    fun containers(): Flow<List<Container>>

    /**
     * Restarts one of the [containers], and returns once Docker has started it again, or after a minute without an
     * answer. A container which isn't running is started.
     *
     * @param environment the [Container.environment]
     * @param host the [Container.host]
     * @param name the [Container.name]
     */
    suspend fun restart(environment: DeviceEnvironment, host: String, name: String): RestartResult
}
