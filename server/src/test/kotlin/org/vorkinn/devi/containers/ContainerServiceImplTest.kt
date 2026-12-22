package org.vorkinn.devi.containers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.vorkinn.devi.devices.DeviceEnvironment

class ContainerServiceImplTest {

    @Test
    fun `sends a host's containers together rather than a list for each`() = runTest {
        val containers = MutableStateFlow(emptyList<Container>())
        val received = mutableListOf<List<Container>>()
        backgroundScope.launch { ContainerServiceImpl(containers).containers().toList(received) }
        delay(10.milliseconds)

        val all = List(50) { container("container-$it") }
        for (container in all) {
            containers.value += container
            delay(10.milliseconds)
        }
        delay(1000.milliseconds)

        assertEquals(listOf(emptyList(), all), received)
    }

    @Test
    fun `has the container's own environment restart it`() = runTest {
        assertEquals(RestartResult.Restarted, service().restart(DeviceEnvironment.PRODUCTION, HOST, "redis"))

        assertEquals(listOf(DeviceEnvironment.PRODUCTION to "redis"), restarted)
    }

    @Test
    fun `restarts nothing which isn't in the list`() = runTest {
        val service = service()

        assertEquals(
            List(3) { RestartResult.Refused("The host no longer reports this container") },
            listOf(
                service.restart(DeviceEnvironment.PRODUCTION, HOST, "caddy"),
                service.restart(DeviceEnvironment.DEV, HOST, "redis"),
                service.restart(DeviceEnvironment.PRODUCTION, "elsewhere", "redis"),
            ),
        )
        assertEquals(emptyList(), restarted)
    }

    @Test
    fun `says that it can't restart containers on a host which it has no way into`() = runTest {
        assertEquals(
            RestartResult.Refused("Devi can't restart containers on this host"),
            service(restartable = setOf(DeviceEnvironment.DEV)).restart(DeviceEnvironment.PRODUCTION, HOST, "redis"),
        )
        assertEquals(emptyList(), restarted)
    }

    private val restarted = mutableListOf<Pair<DeviceEnvironment, String>>()

    /** With `redis` in production and `caddy` in dev. */
    private fun service(restartable: Set<DeviceEnvironment> = DeviceEnvironment.entries.toSet()) =
        ContainerServiceImpl(
            MutableStateFlow(listOf(container("redis", DeviceEnvironment.PRODUCTION), container("caddy"))),
            restartable.associateWith { environment ->
                { name ->
                    restarted += environment to name
                    RestartResult.Restarted
                }
            },
        )
}
