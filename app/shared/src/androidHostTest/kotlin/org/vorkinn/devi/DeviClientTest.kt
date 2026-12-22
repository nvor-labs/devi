@file:OptIn(ExperimentalCoroutinesApi::class)

package org.vorkinn.devi

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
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
import org.vorkinn.devi.containers.RestartResult
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.ScreenshotResult
import org.vorkinn.devi.devices.UpdateResult
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestDetail
import org.vorkinn.devi.releases.StartResult

private val NO_ANSWER =
    StartResult.Refused(
        "No answer from the server. It may have started all the same, so check GitHub before trying again"
    )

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

        collecting(DeviClient({ token }, serverUrl(port), firstRetryDelay = 50.milliseconds)) { received ->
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
            collecting(DeviClient({ tokens.removeFirst() }, url, firstRetryDelay = 50.milliseconds)) { received ->
                received.await(webhooks)
            }
        }
    }

    @Test
    fun `reconnects when the connection is cut`() {
        val prs = MutableStateFlow(webhooks)

        withServer(prs) { url ->
            TcpProxy(url.port).use { proxy ->
                val client = DeviClient({ TOKEN }, serverUrl(proxy.port), firstRetryDelay = 50.milliseconds)
                collecting(client) { received ->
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
                val client = DeviClient({ TOKEN }, serverUrl(proxy.port), firstRetryDelay = 50.milliseconds)
                collecting(client) { received ->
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
                val client =
                    DeviClient(
                        { TOKEN },
                        serverUrl(proxy.port),
                        pingInterval = 1.seconds,
                        firstRetryDelay = 50.milliseconds,
                    )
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
    fun `starts again at the first delay once it has been connected`() {
        val attempts = CopyOnWriteArrayList<TimeSource.Monotonic.ValueTimeMark>()
        val client = { url: String ->
            DeviClient(
                {
                    attempts += TimeSource.Monotonic.markNow()
                    if (attempts.size <= 3) error("Offline")
                    TOKEN
                },
                url,
                firstRetryDelay = 100.milliseconds,
            )
        }

        // A completed stream is a lost connection too, so this server makes the client connect over and over.
        withServer(flowOf(webhooks)) { url ->
            collecting(client(url)) {
                runBlocking { withTimeout(30.seconds) { while (attempts.size < 6) delay(10) } }
            }
        }

        // It would be 1.6 seconds if the delay had kept doubling.
        val gap = attempts[5] - attempts[4]
        assertTrue(gap < 1.seconds, "Waited $gap after having been connected")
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
                val client = DeviClient({ TOKEN }, url, firstRetryDelay = 50.milliseconds)
                withTimeout(20.seconds) { client.notifications.register("phone") }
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

    @Test
    fun `asks the server to merge and receives what came of it`() {
        val received = mutableListOf<Pair<String, String>>()
        val merge: suspend (String, String) -> MergeResult = { id, headRefOid ->
            received += id to headRefOid
            MergeResult.Refused("Checks are failing")
        }

        withServer(flowOf(emptyList()), merge = merge) { url ->
            val result = runBlocking {
                withTimeout(10.seconds) { DeviClient({ TOKEN }, url).merge("PR_1", "abc123") }
            }

            assertEquals(MergeResult.Refused("Checks are failing"), result)
        }

        assertEquals(listOf("PR_1" to "abc123"), received)
    }

    @Test
    fun `a merge which gets no answer is reported, and not asked for again`() {
        var tokensAsked = 0
        val client =
            DeviClient({
                tokensAsked++
                error("Offline")
            })

        val result = runBlocking { client.merge("PR_1", "abc123") }

        assertEquals(
            MergeResult.Refused("No answer from the server, so check the pull request before trying again"),
            result,
        )
        assertEquals(1, tokensAsked)
    }

    @Test
    fun `receives the projects`() {
        val projects = listOf(project("countdown-server"))

        withServer(flowOf(emptyList()), projects = flowOf(projects)) { url ->
            val received = runBlocking {
                withTimeout(10.seconds) { DeviClient({ TOKEN }, url).projects().first() }
            }

            assertEquals(projects, received)
        }
    }

    @Test
    fun `asks the server for a release and receives what came of it`() {
        val received = mutableListOf<Triple<String, String, String>>()
        val release: suspend (String, String, String) -> StartResult = { repo, tag, commit ->
            received += Triple(repo, tag, commit)
            StartResult.Refused("v1.43.0 is there already")
        }

        withServer(flowOf(emptyList()), release = release) { url ->
            val result = runBlocking {
                withTimeout(10.seconds) { DeviClient({ TOKEN }, url).release("nvor-labs/devi", "v1.43.0", "abc123") }
            }

            assertEquals(StartResult.Refused("v1.43.0 is there already"), result)
        }

        assertEquals(listOf(Triple("nvor-labs/devi", "v1.43.0", "abc123")), received)
    }

    @Test
    fun `asks the server for a promotion and receives what came of it`() {
        val received = mutableListOf<Pair<String, String>>()
        val promote: suspend (String, String) -> StartResult = { repo, tag ->
            received += repo to tag
            StartResult.Started
        }

        withServer(flowOf(emptyList()), promote = promote) { url ->
            val result = runBlocking {
                withTimeout(10.seconds) { DeviClient({ TOKEN }, url).promote("nvor-labs/devi", "v1.43.0") }
            }

            assertEquals(StartResult.Started, result)
        }

        assertEquals(listOf("nvor-labs/devi" to "v1.43.0"), received)
    }

    @Test
    fun `a release or promotion which gets no answer is reported, and not asked for again`() {
        var tokensAsked = 0
        val client =
            DeviClient({
                tokensAsked++
                error("Offline")
            })

        val results = runBlocking {
            listOf(client.release("nvor-labs/devi", "v1.43.0", "abc123"), client.promote("nvor-labs/devi", "v1.43.0"))
        }

        assertEquals(listOf(NO_ANSWER, NO_ANSWER), results)
        assertEquals(2, tokensAsked)
    }

    @Test
    fun `gives up on a promotion which isn't answered within 30 seconds`() = runTest {
        val client = DeviClient({ awaitCancellation() })

        val result = client.promote("nvor-labs/devi", "v1.43.0")

        assertEquals(NO_ANSWER, result)
        assertEquals(30_000, currentTime)
    }

    @Test
    fun `asks the server to restart a container and receives what came of it`() {
        val received = mutableListOf<Triple<DeviceEnvironment, String, String>>()
        val restart: suspend (DeviceEnvironment, String, String) -> RestartResult = { environment, host, name ->
            received += Triple(environment, host, name)
            RestartResult.Refused("No such container")
        }

        withServer(flowOf(emptyList()), restart = restart) { url ->
            val result = runBlocking {
                withTimeout(10.seconds) {
                    DeviClient({ TOKEN }, url).restart(container("redis", host = "countdown-prod"))
                }
            }

            assertEquals(RestartResult.Refused("No such container"), result)
        }

        assertEquals(listOf(Triple(DeviceEnvironment.PRODUCTION, "countdown-prod", "redis")), received)
    }

    @Test
    fun `a restart which gets no answer within 75 seconds is reported, and not asked for again`() = runTest {
        var tokensAsked = 0
        val client =
            DeviClient({
                tokensAsked++
                awaitCancellation()
            })

        assertEquals(
            RestartResult.Refused("No answer from the server, so check the container before trying again"),
            client.restart(container()),
        )
        assertEquals(1, tokensAsked)
        assertEquals(75_000, currentTime)
    }

    @Test
    fun `asks the server for a tablet's screenshot and receives all of it`() {
        val png = Random(seed = 1).nextBytes(3_000_000)
        val asked = CopyOnWriteArrayList<String>()
        val screenshot: suspend (String) -> ScreenshotResult = {
            asked += it
            ScreenshotResult.Taken(png)
        }

        withServer(flowOf(emptyList()), screenshot = screenshot) { url ->
            val result = runBlocking {
                withTimeout(20.seconds) { DeviClient({ TOKEN }, url).devices.screenshot("a1b2c3d4e5f6") }
            }

            assertContentEquals(png, assertIs<ScreenshotResult.Taken>(result).png)
        }
        assertEquals(listOf("a1b2c3d4e5f6"), asked.toList())
    }

    @Test
    fun `gives up on a screenshot after 30 seconds`() = runTest {
        val client = DeviClient({ awaitCancellation() })

        assertEquals(
            ScreenshotResult.Refused("No answer from the server"),
            client.devices.screenshot("a1b2c3d4e5f6"),
        )
        assertEquals(30_000, currentTime)
    }

    @Test
    fun `asks the server to have a tablet check for an update`() {
        val results =
            listOf(
                UpdateResult.UpToDate,
                UpdateResult.Installing("v2.139.0"),
                UpdateResult.Installed("v2.139.0"),
                UpdateResult.Started,
                UpdateResult.Refused("The tablet didn't answer"),
            )

        withServer(flowOf(emptyList()), checkForUpdate = { results[it.toInt()] }) { url ->
            val received = runBlocking {
                withTimeout(20.seconds) {
                    results.indices.map { DeviClient({ TOKEN }, url).devices.checkForUpdate("$it") }
                }
            }

            assertEquals(results, received)
        }
    }

    @Test
    fun `gives up on a check for an update after 90 seconds`() = runTest {
        val client = DeviClient({ awaitCancellation() })

        assertEquals(
            UpdateResult.Refused("No answer from the server. The tablet may be checking all the same"),
            client.devices.checkForUpdate("a1b2c3d4e5f6"),
        )
        assertEquals(90_000, currentTime)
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
