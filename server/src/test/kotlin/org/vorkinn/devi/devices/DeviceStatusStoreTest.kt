package org.vorkinn.devi.devices

import io.lettuce.core.KillArgs
import io.lettuce.core.RedisURI
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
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
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceStatusStoreTest {

    private val devices = MutableStateFlow<List<Device>>(emptyList())

    @BeforeTest fun reset() = TestRedis.reset()

    @Test
    fun `reads every tablet at the start`() {
        TestRedis.write(KITCHEN, deviceJson())
        TestRedis.write(HALL, OLD_DEVICE_JSON)

        withStore {
            awaitIds(KITCHEN, HALL)

            assertEquals(device(), devices.value.single { it.id == KITCHEN })
        }
    }

    @Test
    fun `follows a tablet as it changes`() {
        TestRedis.write(KITCHEN, deviceJson())

        withStore {
            awaitIds(KITCHEN)

            TestRedis.write(KITCHEN, deviceJson(name = "Kitchen wall"))
            awaitDevices { it.single().name == "Kitchen wall" }

            TestRedis.write(HALL, deviceJson(name = "Hall"))
            awaitIds(KITCHEN, HALL)
        }
    }

    @Test
    fun `drops a tablet which has been removed`() {
        TestRedis.write(KITCHEN, deviceJson())
        TestRedis.write(HALL, deviceJson(name = "Hall"))

        withStore {
            awaitIds(KITCHEN, HALL)

            TestRedis.remove(KITCHEN)

            awaitIds(HALL)
        }
    }

    @Test
    fun `reads everything again after losing the connection`() {
        TestRedis.write(KITCHEN, deviceJson())
        TestRedis.write(HALL, deviceJson(name = "Hall"))

        withStore {
            awaitIds(KITCHEN, HALL)

            // Nothing tells of these changes, as when they are made while the connection is down.
            TestRedis.admin.hdel("v1:device-status", HALL)
            TestRedis.write(KITCHEN, deviceJson(name = "Kitchen wall"), publish = false)
            killConnections()

            awaitDevices { it.map { device -> device.name } == listOf("Kitchen wall") }

            // The new connection is told of changes too.
            TestRedis.write(HALL, deviceJson(name = "Hall"))
            awaitIds(KITCHEN, HALL)
        }
    }

    @Test
    fun `keeps what it knew while there is no connection`() {
        TestRedis.write(KITCHEN, deviceJson())

        withStore {
            awaitIds(KITCHEN)

            TestRedis.acl("SETUSER", "devi", "off")
            killConnections()
            delay(500.milliseconds)
            assertEquals(listOf(device()), devices.value)

            TestRedis.write(HALL, deviceJson(name = "Hall"), publish = false)
            TestRedis.acl("SETUSER", "devi", "on")
            awaitIds(KITCHEN, HALL)
        }
    }

    @Test
    fun `replaces a connection which has silently died`() {
        DeafeningProxy(TestRedis.port).use { proxy ->
            withStore(TestRedis.uri(proxy.port).apply { timeout = java.time.Duration.ofMillis(500) }) {
                TestRedis.write(KITCHEN, deviceJson())
                awaitIds(KITCHEN)

                TestRedis.write(HALL, deviceJson(name = "Hall"), publish = false)
                proxy.deafen()

                awaitIds(KITCHEN, HALL)
            }
        }
    }

    @Test
    fun `waits longer after each failed attempt, up to a limit`() = runTest {
        val attempts = Channel<Long>(Channel.UNLIMITED)
        ServerSocket(0).use { server ->
            thread(isDaemon = true) {
                untilClosed { while (true) server.accept().use { attempts.trySend(currentTime) } }
            }
            val uri = redisUri("redis://127.0.0.1:${server.localPort}", "test-password")
            val running = launch {
                DeviceStatusStore(DeviceEnvironment.DEV, uri, devices, maxRetryDelay = 5.seconds).run()
            }

            val times = List(6) { attempts.receive().milliseconds }
            running.cancelAndJoin()

            assertEquals(listOf(1, 2, 4, 5, 5).map { it.seconds }, times.zipWithNext { a, b -> b - a })
        }
    }

    @Test
    fun `an entry it can't read doesn't lose the others`() {
        TestRedis.write(HALL, """{"version": 1""")
        TestRedis.write("000000000000", """{"received_at": "yesterday", "name": null, "version": "1"}""")
        TestRedis.write(KITCHEN, deviceJson())

        withStore {
            awaitIds(KITCHEN)

            TestRedis.write(KITCHEN, "not JSON")
            TestRedis.write(HALL, deviceJson(name = "Hall"))

            // It still has what the tablet last said that made sense.
            awaitIds(KITCHEN, HALL)
            assertEquals(device(), devices.value.single { it.id == KITCHEN })
        }
    }

    @Test
    fun `leaves the other environment's tablets alone`() {
        val production = device(environment = DeviceEnvironment.PRODUCTION)
        devices.value = listOf(production)
        TestRedis.write(KITCHEN, deviceJson())

        withStore {
            awaitDevices { it == listOf(production, device()) }

            TestRedis.remove(KITCHEN)

            awaitDevices { it == listOf(production) }
        }
    }

    @Test
    fun `never tries what its user isn't allowed to do`() {
        TestRedis.write(KITCHEN, deviceJson())

        withStore {
            awaitIds(KITCHEN)
            TestRedis.write(HALL, deviceJson(name = "Hall"))
            awaitIds(KITCHEN, HALL)
            delay(500.milliseconds) // A few pings.
        }

        assertEquals(emptyList(), TestRedis.admin.aclLog())
    }

    private fun killConnections() {
        TestRedis.admin.clientKill(KillArgs.Builder.user("devi"))
    }

    private suspend fun awaitIds(vararg ids: String) = awaitDevices { list ->
        list.map { it.id }.toSet() == ids.toSet()
    }

    private suspend fun awaitDevices(condition: (List<Device>) -> Boolean) {
        withTimeout(10.seconds) { devices.first(condition) }
    }

    /** Runs [block] while a store fills [devices] with dev's tablets. */
    private fun withStore(
        uri: RedisURI = TestRedis.uri(),
        pingInterval: Duration = 100.milliseconds,
        block: suspend () -> Unit,
    ) = runBlocking {
        val store =
            DeviceStatusStore(
                DeviceEnvironment.DEV,
                uri,
                devices,
                pingInterval = pingInterval,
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

/** Runs [block], which ends when the socket it uses is closed. */
private fun untilClosed(block: () -> Unit) {
    try {
        block()
    } catch (_: IOException) {
        // It has been closed.
    }
}

/** Forwards connections to [targetPort], and can stop passing anything on over the open ones without closing them. */
private class DeafeningProxy(targetPort: Int) : AutoCloseable {
    private class Connection {
        @Volatile var deaf = false
    }

    private val listener = ServerSocket(0)
    private val connections = CopyOnWriteArrayList<Connection>()

    val port: Int
        get() = listener.localPort

    init {
        thread(isDaemon = true) {
            untilClosed {
                while (true) {
                    val client = listener.accept()
                    val server = Socket("127.0.0.1", targetPort)
                    val connection = Connection().also { connections += it }
                    pump(connection, client, server)
                    pump(connection, server, client)
                }
            }
        }
    }

    fun deafen() = connections.forEach { it.deaf = true }

    private fun pump(connection: Connection, from: Socket, to: Socket) =
        thread(isDaemon = true) {
            untilClosed {
                val buffer = ByteArray(8192)
                while (true) {
                    val count = from.getInputStream().read(buffer)
                    if (count < 0) break
                    if (!connection.deaf) to.getOutputStream().write(buffer, 0, count)
                }
            }
            if (!connection.deaf) to.close()
        }

    override fun close() = listener.close()
}
