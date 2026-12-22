package org.vorkinn.devi.devices

import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.vorkinn.devi.containers.CADDY
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.FAILED_CONTAINER_JSON
import org.vorkinn.devi.containers.SONARR
import org.vorkinn.devi.containers.container
import org.vorkinn.devi.containers.containerJson
import org.vorkinn.devi.notifications.ContainerWatcher
import org.vorkinn.devi.notifications.Notification

private val SETTLE_TIME = 1.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceStatusStoreTest {

    private val devices = MutableStateFlow<List<Device>>(emptyList())
    private val containers = MutableStateFlow<List<Container>>(emptyList())
    private val notifications = Channel<Notification>(Channel.UNLIMITED)

    @BeforeTest fun reset() = TestMosquitto.reset()

    @Test
    fun `has every tablet the broker knows once connected`() {
        TestMosquitto.write(KITCHEN, deviceJson())
        TestMosquitto.write(HALL, OLD_DEVICE_JSON)

        withStore {
            awaitIds(KITCHEN, HALL)

            assertEquals(device(), devices.value.single { it.id == KITCHEN })
        }
    }

    @Test
    fun `follows a tablet as it changes`() {
        TestMosquitto.write(KITCHEN, deviceJson())

        withStore {
            awaitIds(KITCHEN)

            TestMosquitto.write(KITCHEN, deviceJson(name = "Kitchen wall"))
            awaitDevices { it.single().name == "Kitchen wall" }

            TestMosquitto.write(HALL, deviceJson(name = "Hall"))
            awaitIds(KITCHEN, HALL)
        }
    }

    @Test
    fun `drops a tablet which is removed`() {
        TestMosquitto.write(KITCHEN, deviceJson())
        TestMosquitto.write(HALL, deviceJson(name = "Hall"))

        withStore {
            awaitIds(KITCHEN, HALL)

            TestMosquitto.remove(KITCHEN)

            awaitIds(HALL)
        }
    }

    @Test
    fun `a removal of a tablet it never had changes nothing`() {
        TestMosquitto.write(KITCHEN, deviceJson())

        withStore {
            awaitIds(KITCHEN)

            TestMosquitto.remove("000000000000")
            TestMosquitto.write(HALL, deviceJson(name = "Hall"))

            awaitIds(KITCHEN, HALL)
        }
    }

    @Test
    fun `after losing the connection it keeps every tablet until it knows which were removed meanwhile`() {
        TestMosquitto.write(KITCHEN, deviceJson())
        TestMosquitto.write(HALL, deviceJson(name = "Hall"))

        TcpProxy(TestMosquitto.port).use { proxy ->
            withStore(TestMosquitto.broker(proxy.port)) {
                awaitIds(KITCHEN, HALL)

                proxy.refusing = true
                proxy.cut()
                TestMosquitto.remove(HALL)
                TestMosquitto.write(KITCHEN, deviceJson(name = "Kitchen wall"))
                delay(300.milliseconds)
                assertEquals(setOf("Kitchen", "Hall"), devices.value.map { it.name }.toSet())

                proxy.refusing = false
                awaitDevices { list -> list.any { it.name == "Kitchen wall" } }
                assertEquals(setOf(KITCHEN, HALL), devices.value.map { it.id }.toSet())

                awaitIds(KITCHEN)

                // It is still told of changes after that.
                TestMosquitto.write(HALL, deviceJson(name = "Hall"))
                awaitIds(KITCHEN, HALL)
            }
        }
    }

    @Test
    fun `drops only its own environment's tablets when the broker doesn't have them`() {
        val production = device(HALL, DeviceEnvironment.PRODUCTION)
        devices.value = listOf(production, device(HALL))
        TestMosquitto.write(KITCHEN, deviceJson())

        withStore {
            awaitDevices { it == listOf(production, device()) }

            TestMosquitto.remove(KITCHEN)

            awaitDevices { it == listOf(production) }
        }
    }

    @Test
    fun `replaces a connection which has silently died`() {
        TestMosquitto.write(KITCHEN, deviceJson())

        TcpProxy(TestMosquitto.port).use { proxy ->
            val broker = DeviceBroker("127.0.0.1", proxy.port, "test-password", keepAlive = 1.seconds)
            withStore(broker) {
                awaitIds(KITCHEN)

                proxy.deafen()
                TestMosquitto.write(HALL, deviceJson(name = "Hall"))

                awaitIds(KITCHEN, HALL)
            }
        }
    }

    @Test
    fun `ignores a message older than what it has`() {
        TestMosquitto.write(KITCHEN, deviceJson(name = "New", receivedAt = "2026-01-02T03:04:05.250000Z"))

        withStore {
            awaitIds(KITCHEN)

            TestMosquitto.write(KITCHEN, deviceJson(name = "Old", receivedAt = "2026-01-02T03:04:05.000000Z"))
            TestMosquitto.write(HALL, deviceJson(name = "Hall"))
            awaitIds(KITCHEN, HALL)

            assertEquals("New", devices.value.single { it.id == KITCHEN }.name)
        }
    }

    @Test
    fun `a message it can't read doesn't lose the others, nor what it had`() {
        TestMosquitto.write(HALL, """{"version": 1""")
        TestMosquitto.write("000000000000", """{"received_at": "yesterday", "name": null, "version": "1"}""")
        TestMosquitto.write(KITCHEN, deviceJson())

        withStore {
            awaitIds(KITCHEN)

            TestMosquitto.write(KITCHEN, "not JSON")
            TestMosquitto.write(HALL, deviceJson(name = "Hall"))

            awaitIds(KITCHEN, HALL)
            assertEquals(device(), devices.value.single { it.id == KITCHEN })
        }
    }

    @Test
    fun `follows the containers beside the tablets`() {
        TestMosquitto.write(KITCHEN, deviceJson())
        TestMosquitto.writeContainer(CADDY, containerJson())
        val production = container(environment = DeviceEnvironment.PRODUCTION)
        containers.value = listOf(production, container("removed-meanwhile"))

        withStore {
            awaitIds(KITCHEN)
            awaitContainers { it == listOf(production, container()) }

            TestMosquitto.writeContainer(CADDY, containerJson(health = "unhealthy"))
            awaitContainers { it == listOf(production, container().copy(health = ContainerHealth.UNHEALTHY)) }

            TestMosquitto.writeContainer(SONARR, FAILED_CONTAINER_JSON)
            awaitContainers { list -> list.map { it.name } == listOf(CADDY, CADDY, SONARR) }
            assertEquals(listOf(device()), devices.value)
        }
    }

    @Test
    fun `drops a container once its message lapses, which the broker doesn't tell of`() {
        TestMosquitto.writeContainer(CADDY, containerJson())
        TestMosquitto.writeContainer(SONARR, FAILED_CONTAINER_JSON, expiry = 3.seconds)

        withStore {
            awaitContainers { it.size == 2 }

            awaitContainers { it == listOf(container()) }
        }
    }

    @Test
    fun `keeps a container whose next message comes before the last one lapses`() {
        TestMosquitto.writeContainer(CADDY, containerJson(), expiry = 2.seconds)
        TestMosquitto.writeContainer(SONARR, FAILED_CONTAINER_JSON, expiry = 3.seconds)

        withStore {
            awaitContainers { it.size == 2 }

            TestMosquitto.writeContainer(CADDY, containerJson())

            awaitContainers { list -> list.none { it.name == SONARR } }
            assertEquals(listOf(container()), containers.value)
        }
    }

    @Test
    fun `keeps what lapses while there is no connection`() {
        TestMosquitto.writeContainer(CADDY, containerJson(), expiry = 2.seconds)

        TcpProxy(TestMosquitto.port).use { proxy ->
            withStore(TestMosquitto.broker(proxy.port)) {
                awaitContainers { it.size == 1 }

                proxy.refusing = true
                proxy.cut()
                delay(2500.milliseconds)
                assertEquals(listOf(container()), containers.value)

                proxy.refusing = false
                awaitContainers { it.isEmpty() }
            }
        }
    }

    @Test
    fun `tells of a container which becomes unhealthy, but not of one which was at the start`() {
        TestMosquitto.writeContainer(SONARR, containerJson(health = "unhealthy"))
        TestMosquitto.writeContainer(CADDY, containerJson())

        withStore {
            awaitContainers { it.size == 2 }
            delay(SETTLE_TIME * 2)

            TestMosquitto.writeContainer(SONARR, containerJson(health = "unhealthy"))
            TestMosquitto.writeContainer(CADDY, containerJson(health = "unhealthy"))

            assertEquals("caddy on nikolai-server", nextNotification())
        }
    }

    @Test
    fun `tells of a container which became unhealthy while there was no connection`() {
        TestMosquitto.writeContainer(CADDY, containerJson())

        TcpProxy(TestMosquitto.port).use { proxy ->
            withStore(TestMosquitto.broker(proxy.port)) {
                awaitContainers { it.size == 1 }
                delay(SETTLE_TIME * 2)

                proxy.refusing = true
                proxy.cut()
                TestMosquitto.writeContainer(CADDY, containerJson(health = "unhealthy"))
                proxy.refusing = false

                assertEquals("caddy on nikolai-server", nextNotification())
            }
        }
    }

    @Test
    fun `waits longer each time the broker doesn't take the password`() = runTest {
        val attempts = Channel<Long>(Channel.UNLIMITED)
        TcpProxy(TestMosquitto.port, onAccept = { attempts.trySend(currentTime) }).use { proxy ->
            assertGrowingWaits(attempts, TestMosquitto.broker(proxy.port, password = "wrong"))
        }
        assertEquals(emptyList(), devices.value)
    }

    @Test fun `waits longer each time the connection closes at once`() = runTest { assertGrowingWaits {} }

    @Test
    fun `waits longer each time the broker takes the connection but not the subscription`() = runTest {
        assertGrowingWaits {
            val input = it.getInputStream()
            input.read()
            input.readNBytes(input.read()) // The rest of CONNECT, which is short enough for its length to be one byte.
            // CONNACK: success, with "x" as the client's ID.
            it.getOutputStream().write(byteArrayOf(0x20, 7, 0, 0, 4, 0x12, 0, 1, 'x'.code.toByte()))
            assertEquals(0x82, input.read(), "The next message is SUBSCRIBE")
        }
    }

    @Test
    fun `waits longer each time there is no answer`() = runTest {
        // Reads until the client gives up.
        assertGrowingWaits { it.getInputStream().readAllBytes() }
    }

    /** Checks the waits between attempts at a broker which does [serve] with each connection and then closes it. */
    private suspend fun TestScope.assertGrowingWaits(serve: (Socket) -> Unit) {
        val attempts = Channel<Long>(Channel.UNLIMITED)
        ServerSocket(0).use { server ->
            thread(isDaemon = true) {
                untilClosed {
                    while (true) {
                        server.accept().use {
                            attempts.trySend(currentTime)
                            untilClosed { serve(it) }
                        }
                    }
                }
            }
            val broker = DeviceBroker("127.0.0.1", server.localPort, "test-password", timeout = 200.milliseconds)
            assertGrowingWaits(attempts, broker)
        }
    }

    /** @param attempts the test's time at each attempt to connect to [broker] */
    private suspend fun TestScope.assertGrowingWaits(attempts: Channel<Long>, broker: DeviceBroker) {
        val store = DeviceStatusStore(DeviceEnvironment.DEV, broker, devices, containers, maxRetryDelay = 5.seconds)
        val running = launch { store.run() }

        val times = List(6) { attempts.receive().milliseconds }
        running.cancelAndJoin()

        assertEquals(listOf(1, 2, 4, 5, 5).map { it.seconds }, times.zipWithNext { a, b -> b - a })
    }

    private suspend fun awaitIds(vararg ids: String) = awaitDevices { list ->
        list.map { it.id }.toSet() == ids.toSet()
    }

    private suspend fun awaitDevices(condition: (List<Device>) -> Boolean) {
        withTimeout(10.seconds) { devices.first(condition) }
    }

    /** What the next notification says. */
    private suspend fun nextNotification() = withTimeout(10.seconds) { notifications.receive() }.body

    private suspend fun awaitContainers(condition: (List<Container>) -> Boolean) {
        withTimeout(10.seconds) { containers.first(condition) }
    }

    /** Runs [block] while a store fills [devices] with dev's tablets, and [containers] with its containers. */
    private fun withStore(broker: DeviceBroker = TestMosquitto.broker(), block: suspend () -> Unit) = runBlocking {
        val store =
            DeviceStatusStore(
                DeviceEnvironment.DEV,
                broker,
                devices,
                containers,
                ContainerWatcher { notifications.trySend(it) },
                settleTime = SETTLE_TIME,
                firstRetryDelay = 50.milliseconds,
                maxRetryDelay = 200.milliseconds,
            )
        val running = launch { store.run() }
        try {
            block()
        } finally {
            running.cancelAndJoin()
        }
    }
}
