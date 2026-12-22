package org.vorkinn.devi.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import org.vorkinn.devi.containers.CADDY
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.ContainerStatus
import org.vorkinn.devi.containers.HOST
import org.vorkinn.devi.containers.SONARR
import org.vorkinn.devi.containers.container
import org.vorkinn.devi.devices.DeviceEnvironment

class ContainerWatcherTest {

    private val sent = mutableListOf<Notification>()
    private val watcher = ContainerWatcher { sent += it }

    private val healthy = container()
    private val unhealthy = healthy.copy(health = ContainerHealth.UNHEALTHY)

    private fun news(vararg containers: Container): List<String> {
        sent.clear()
        containers.forEach(watcher::seen)
        return sent.map { it.body }
    }

    @Test
    fun `tells of a container which becomes unhealthy, once`() {
        watcher.start()

        assertEquals(emptyList(), news(healthy))
        assertEquals(listOf("caddy on nikolai-server"), news(unhealthy))
        assertEquals(
            listOf(
                Notification(
                    "Container unhealthy",
                    "caddy on nikolai-server",
                    Subject.Container(DeviceEnvironment.DEV, HOST, CADDY),
                )
            ),
            sent,
        )
        assertEquals(emptyList(), news(unhealthy, unhealthy))
    }

    @Test
    fun `tells again once it has recovered in between`() {
        watcher.start()

        assertEquals(2, news(unhealthy, healthy, unhealthy).size)
    }

    @Test
    fun `tells again after a restart, even if nothing was reported in between`() {
        watcher.start()
        val restarted = unhealthy.copy(startedAt = checkNotNull(unhealthy.startedAt) + 1.minutes)

        assertEquals(2, news(unhealthy, restarted).size)
    }

    @Test
    fun `tells of a container it hasn't seen before`() {
        watcher.start()

        assertEquals(listOf("sonarr on nikolai-server"), news(unhealthy.copy(name = SONARR)))
    }

    @Test
    fun `says nothing of those which were unhealthy at the start, until they become so again`() {
        assertEquals(emptyList(), news(unhealthy))

        watcher.start()

        assertEquals(emptyList(), news(unhealthy))
        assertEquals(1, news(healthy, unhealthy).size)
    }

    @Test
    fun `says nothing of a container which is starting, or has stopped with the health it had`() {
        watcher.start()

        assertEquals(
            emptyList(),
            news(
                healthy.copy(health = ContainerHealth.STARTING),
                healthy.copy(health = null),
                unhealthy.copy(status = ContainerStatus.EXITED, exitCode = 137),
            ),
        )
    }

    @Test
    fun `tells containers with the same name on different hosts apart`() {
        watcher.start()

        assertEquals(
            listOf("caddy on nikolai-server", "caddy on countdown-prod"),
            news(unhealthy, unhealthy.copy(host = "countdown-prod")),
        )
    }
}
