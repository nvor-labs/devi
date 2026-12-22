package org.vorkinn.devi.containers

import java.net.ServerSocket
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class ContainerRestarterTest {

    @BeforeTest fun forget() = TestSshd.forget()

    private fun restart(name: String, host: RestartHost = TestSshd.host(), timeout: Duration = 30.seconds) =
        runBlocking {
            withTimeout(20.seconds) { ContainerRestarter(host, timeout).restart(name) }
        }

    @Test
    fun `sends the host the container's name and nothing else`() {
        assertEquals(RestartResult.Restarted, restart("countdown-redis-1"))

        assertEquals(listOf("countdown-redis-1"), TestSshd.asked())
    }

    @Test
    fun `passes on why Docker didn't`() =
        assertEquals(
            RestartResult.Refused("Error response from daemon: No such container: missing"),
            restart("missing"),
        )

    @Test
    fun `says so when the host gives no reason`() =
        assertEquals(RestartResult.Refused("The host couldn't restart it, and didn't say why"), restart("silent"))

    @Test
    fun `asks nothing of a host with another key than it should have`() {
        val impostor = TestSshd.host(hostKey = TestSshd.publicKey("/tmp/other-key"))

        assertEquals(
            RestartResult.Refused("Couldn't sign in to the host, so nothing was restarted"),
            restart("redis", impostor),
        )

        assertEquals(emptyList(), TestSshd.asked())
    }

    @Test
    fun `reports a host which doesn't take the key`() {
        val stranger = TestSshd.host(privateKey = "other-key")

        assertEquals(
            RestartResult.Refused("Couldn't sign in to the host, so nothing was restarted"),
            restart("redis", stranger),
        )

        assertEquals(emptyList(), TestSshd.asked())
    }

    @Test
    fun `reports a host which can't be reached`() {
        val nobody = TestSshd.host(port = ServerSocket(0).use { it.localPort })

        assertEquals(
            RestartResult.Refused("Couldn't sign in to the host, so nothing was restarted"),
            restart("redis", nobody),
        )
    }

    @Test
    fun `gives up on a restart which takes too long, without saying that it failed`() =
        assertEquals(
            RestartResult.Refused("The host didn't confirm it, so check the container before trying again"),
            restart("slow", timeout = 2.seconds),
        )

    @Test
    fun `doesn't say that a restart failed if the connection was lost during it`() =
        assertEquals(
            RestartResult.Refused("The host didn't confirm it, so check the container before trying again"),
            restart("dropped"),
        )
}
