@file:OptIn(ExperimentalCoroutinesApi::class)

package org.vorkinn.devi

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestDetail

class DeviClientTest {

    private val webhooks = listOf(pullRequest(1, "Add webhooks"))
    private val deploy = listOf(pullRequest(2, "Fix deploy"))

    @Test
    fun `sends the access token and receives the pull requests`() {
        withServer(flowOf(webhooks)) { url ->
            val received = runBlocking {
                withTimeout(10.seconds) { DeviClient({ TOKEN }, url).pullRequests().first() }
            }

            assertEquals(webhooks, received)
        }
    }

    @Test
    fun `reconnects with a fresh token after the server restarts`() {
        val port = freePort()
        var token = "first-token"

        collecting(DeviClient({ token }, serverUrl(port))) { received ->
            withServer(MutableStateFlow(webhooks), port, token = "first-token") {
                received.await(webhooks)
            }
            token = "second-token"
            withServer(MutableStateFlow(deploy), port, token = "second-token") {
                received.await(deploy)
            }
        }
    }

    @Test
    fun `asks for another token when the server rejects one`() {
        val tokens = ArrayDeque(listOf("expired-token", TOKEN))

        withServer(MutableStateFlow(webhooks)) { url ->
            collecting(DeviClient({ tokens.removeFirst() }, url)) { received ->
                received.await(webhooks)
            }
        }
    }

    @Test
    fun `reconnects when the connection is cut`() {
        val prs = MutableStateFlow(webhooks)

        withServer(prs) { url ->
            TcpProxy(url.port).use { proxy ->
                collecting(DeviClient({ TOKEN }, serverUrl(proxy.port))) { received ->
                    received.await(webhooks)

                    proxy.cut()
                    prs.value = deploy

                    received.await(deploy)
                }
            }
        }
    }

    @Test
    fun `reconnects when the websocket is closed by something in between`() {
        val prs = MutableStateFlow(webhooks)

        withServer(prs) { url ->
            TcpProxy(url.port).use { proxy ->
                collecting(DeviClient({ TOKEN }, serverUrl(proxy.port))) { received ->
                    received.await(webhooks)

                    proxy.goAway()
                    prs.value = deploy

                    received.await(deploy)
                }
            }
        }
    }

    @Test
    fun `reconnects when the connection goes silently dead`() {
        val prs = MutableStateFlow(webhooks)

        withServer(prs) { url ->
            TcpProxy(url.port).use { proxy ->
                val client = DeviClient({ TOKEN }, serverUrl(proxy.port), pingInterval = 1.seconds)
                collecting(client) { received ->
                    received.await(webhooks)

                    proxy.killSilently()
                    prs.value = deploy

                    received.await(deploy)
                }
            }
        }
    }

    @Test
    fun `closes the connection when the collection is cancelled`() {
        withServer(MutableStateFlow(webhooks)) { url ->
            TcpProxy(url.port).use { proxy ->
                runBlocking {
                    withTimeout(10.seconds) {
                        val client = DeviClient({ TOKEN }, serverUrl(proxy.port))
                        val received = MutableStateFlow(false)
                        val job =
                            launch(Dispatchers.Default) { client.pullRequests().collect { received.value = true } }
                        received.first { it }

                        job.cancelAndJoin()

                        proxy.openConnections.first { it == 0 }
                    }
                }
            }
        }
    }

    @Test
    fun `waits twice as long after each failure, up to 30 seconds`() = runTest {
        val attempts = mutableListOf<Long>()
        val client =
            DeviClient({
                attempts += currentTime
                error("Offline")
            })

        val job = launch { client.pullRequests().collect {} }
        advanceTimeBy(100.seconds)
        job.cancel()

        assertEquals(listOf(0L, 1, 3, 7, 15, 31, 61, 91).map { it * 1000 }, attempts)
    }

    @Test
    fun `starts again at one second once it has been connected`() {
        val attempts = CopyOnWriteArrayList<TimeSource.Monotonic.ValueTimeMark>()
        val client = { url: String ->
            DeviClient(
                {
                    attempts += TimeSource.Monotonic.markNow()
                    if (attempts.size <= 3) error("Offline")
                    TOKEN
                },
                url,
            )
        }

        // A completed stream is a lost connection too, so this server makes the client connect over and over.
        withServer(flowOf(webhooks)) { url ->
            collecting(client(url)) {
                runBlocking { withTimeout(30.seconds) { while (attempts.size < 6) delay(50) } }
            }
        }

        val gap = attempts[5] - attempts[4]
        assertTrue(gap < 3.seconds, "Waited $gap after having been connected")
    }

    @Test
    fun `registers for notifications, trying again until the server takes it`() {
        val received = mutableListOf<String>()
        val register: suspend (String) -> Unit = {
            received += it
            check(received.size > 1) { "Not this time" }
        }

        withServer(flowOf(emptyList()), register = register) { url ->
            runBlocking {
                withTimeout(20.seconds) { DeviClient({ TOKEN }, url).register("phone") }
            }
        }

        assertEquals(listOf("phone", "phone"), received)
    }

    @Test
    fun `fetches a pull request's detail by its id`() {
        val detail = detailOf(webhooks.single())
        val asked = mutableListOf<String>()
        val fetch: suspend (String) -> PullRequestDetail = {
            asked += it
            detail
        }

        withServer(flowOf(webhooks), detail = fetch) { url ->
            val received = runBlocking {
                withTimeout(10.seconds) { DeviClient({ TOKEN }, url).pullRequestDetail("PR_1") }
            }

            assertEquals(detail, received)
        }
        assertEquals(listOf("PR_1"), asked)
    }

    @Test
    fun `gives up on a detail which doesn't come within 30 seconds`() = runTest {
        val client = DeviClient({ awaitCancellation() })

        assertFailsWith<TimeoutCancellationException> { client.pullRequestDetail("PR_1") }

        assertEquals(30_000, currentTime)
    }

    private val String.port: Int
        get() = removeSuffix("/rpc").substringAfterLast(':').toInt()

    /** Collects from [client] in the background for as long as [block] runs. */
    private fun collecting(client: DeviClient, block: (received: Received) -> Unit) {
        val received = Received()
        val scope = CoroutineScope(Dispatchers.Default)
        scope.launch { client.pullRequests().collect { received.latest.value = it } }
        try {
            block(received)
        } finally {
            scope.cancel()
        }
    }

    private class Received {
        val latest = MutableStateFlow<List<PullRequest>?>(null)

        fun await(expected: List<PullRequest>) {
            runBlocking { withTimeout(15.seconds) { latest.first { it == expected } } }
        }
    }
}
