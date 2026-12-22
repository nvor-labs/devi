package org.vorkinn.devi.hosts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class HostServiceImplTest {

    private var fetches = 0
    private var fetch: () -> List<Host> = { listOf(host()) }
    private val service = HostServiceImpl {
        fetches++
        fetch()
    }

    @Test
    fun `sends the hosts again only when they have changed`() = runTest {
        val received = mutableListOf<List<Host>>()
        backgroundScope.launch { service.hosts().toList(received) }

        advanceTimeBy(5.minutes)
        assertEquals(listOf(listOf(host())), received)

        fetch = { listOf(host(), host("new-server")) }
        advanceTimeBy(31.seconds)
        assertEquals(listOf(listOf(host()), listOf(host(), host("new-server"))), received)
    }

    @Test
    fun `asks only while someone is watching`() = runTest {
        advanceTimeBy(5.minutes)
        assertEquals(0, fetches)

        val watching = backgroundScope.launch { service.hosts().collect {} }
        advanceTimeBy(1.seconds)
        assertEquals(1, fetches)
        watching.cancel()

        advanceTimeBy(5.minutes)
        assertEquals(1, fetches)
    }

    @Test
    fun `tries again after a fetch which failed, with what it had until then`() = runTest {
        val received = mutableListOf<List<Host>>()
        backgroundScope.launch { service.hosts().toList(received) }
        advanceTimeBy(1.seconds)

        fetch = { error("Tailscale is down") }
        advanceTimeBy(2.minutes)
        assertEquals(listOf(listOf(host())), received)

        fetch = { listOf(host("new-server")) }
        advanceTimeBy(31.seconds)
        assertEquals(listOf(listOf(host()), listOf(host("new-server"))), received)
    }

    @Test
    fun `stays open without any hosts, so that the app doesn't keep reconnecting`() = runTest {
        fetch = { emptyList() }
        val received = mutableListOf<List<Host>>()
        val watching = backgroundScope.launch { service.hosts().toList(received) }

        advanceTimeBy(5.minutes)

        assertEquals(listOf(emptyList()), received)
        assertTrue(watching.isActive)
    }
}
