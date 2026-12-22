package org.vorkinn.devi.containers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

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
}
