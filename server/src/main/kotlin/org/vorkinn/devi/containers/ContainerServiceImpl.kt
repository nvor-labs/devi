package org.vorkinn.devi.containers

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.transform
import org.vorkinn.devi.devices.DeviceEnvironment

/** Each minute a host reports all its containers one by one, which this sends the app as a list or two. */
private val MIN_INTERVAL = 1.seconds

/** @param restarters restart a container by its name, on each environment's host which can */
class ContainerServiceImpl(
    private val containers: StateFlow<List<Container>>,
    private val restarters: Map<DeviceEnvironment, suspend (name: String) -> RestartResult> = emptyMap(),
) : ContainerService {
    override fun containers(): Flow<List<Container>> = containers.transform {
        emit(it)
        // Whatever changes meanwhile comes as one, as a StateFlow skips to its latest value.
        delay(MIN_INTERVAL)
    }

    override suspend fun restart(environment: DeviceEnvironment, host: String, name: String): RestartResult {
        val listed = containers.value.any { it.environment == environment && it.host == host && it.name == name }
        val restarter = restarters[environment]
        return when {
            !listed -> RestartResult.Refused("The host no longer reports this container")
            restarter == null -> RestartResult.Refused("Devi can't restart containers on this host")
            else -> restarter(name)
        }
    }
}
