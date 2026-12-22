package org.vorkinn.devi.github

import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.awaitRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.vorkinn.devi.notifications.Notification

class PullRequestStoreTest {

    private val gitHub = MockServer()

    /** The pull requests which the store was told are no longer open. */
    private val closed = Channel<Change.One>(Channel.UNLIMITED)

    private fun one(number: Int) = Change.One("nvor-labs", "devi", number)

    private fun url(number: Int) = "https://github.com/nvor-labs/devi/pull/$number"

    private suspend fun nextClosed() = withTimeout(10.seconds) { closed.receive() }

    private suspend fun assertNoneClosed() {
        delay(500.milliseconds)
        assertNull(closed.tryReceive().getOrNull())
    }

    @AfterTest fun closeServer() = gitHub.close()

    @Test
    fun `the whole list is fetched at the start`() =
        withStore(list(1, 2)) {
            awaitNumbers(1, 2)
        }

    @Test
    fun `a change worth telling is told`() = runBlocking {
        gitHub.enqueueSearchResult(list(1))
        val told = Channel<Notification>(Channel.UNLIMITED)
        val store =
            PullRequestStore(
                GitHubClient(gitHubApolloClient("test-token", gitHub.url())),
                coalesceDelay = 10.milliseconds,
                notify = { told.trySend(it) },
            )
        val running = launch { store.run() }
        withTimeout(10.seconds) { store.pullRequests.first { it.isNotEmpty() } }

        gitHub.enqueuePullRequest(pullRequestJson(number = 1, mergeable = "CONFLICTING"))
        store.refresh(one(1))

        assertEquals("Merge conflict", withTimeout(10.seconds) { told.receive() }.title)
        running.cancelAndJoin()
    }

    @Test
    fun `a changed pull request is replaced in place`() =
        withStore(list(1, 2)) {
            awaitNumbers(1, 2)

            gitHub.enqueuePullRequest(pullRequestJson(number = 2, title = "Renamed"))
            refresh(one(2))

            val prs = withTimeout(10.seconds) { pullRequests.first { prs -> prs.any { it.title == "Renamed" } } }
            assertEquals(listOf(1, 2), prs.map { it.number })
        }

    @Test
    fun `a new pull request goes first`() =
        withStore(list(1)) {
            awaitNumbers(1)

            gitHub.enqueuePullRequest(pullRequestJson(number = 2))
            refresh(one(2))

            awaitNumbers(2, 1)
        }

    @Test
    fun `merged, closed and missing pull requests are removed`() =
        withStore(list(1, 2, 3, 4)) {
            awaitNumbers(1, 2, 3, 4)

            gitHub.enqueuePullRequest(pullRequestJson(number = 1, state = "MERGED", mergeable = "UNKNOWN"))
            refresh(one(1))
            awaitNumbers(2, 3, 4)

            gitHub.enqueuePullRequest(pullRequestJson(number = 2, state = "CLOSED"))
            refresh(one(2))
            awaitNumbers(3, 4)

            gitHub.enqueuePullRequest("null")
            refresh(one(3))
            awaitNumbers(4)
        }

    @Test
    fun `merged, closed and missing pull requests are told of`() =
        withStore(list(1, 2, 3)) {
            awaitNumbers(1, 2, 3)

            gitHub.enqueuePullRequest(pullRequestJson(number = 1, state = "MERGED", mergeable = "UNKNOWN"))
            refresh(one(1))
            assertEquals(one(1), nextClosed())

            gitHub.enqueuePullRequest(pullRequestJson(number = 2, state = "CLOSED"))
            refresh(one(2))
            assertEquals(one(2), nextClosed())

            gitHub.enqueuePullRequest("null")
            refresh(one(3))
            assertEquals(one(3), nextClosed())
        }

    @Test
    fun `an open one is not told of`() =
        withStore(list(1)) {
            awaitNumbers(1)

            gitHub.enqueuePullRequest(pullRequestJson(number = 1, title = "Renamed"))
            refresh(one(1))
            withTimeout(10.seconds) { pullRequests.first { prs -> prs.any { it.title == "Renamed" } } }

            assertNoneClosed()
        }

    @Test
    fun `one with an alert which the list leaves out is looked up, and told of if it's merged`() =
        withStore(list(1), alerted = listOf(url(7))) {
            gitHub.enqueuePullRequest(pullRequestJson(number = 7, state = "MERGED"))

            assertEquals(one(7), nextClosed())
            awaitNumbers(1)
        }

    @Test
    fun `one with an alert which the search missed stays, and is listed again`() =
        withStore(list(1), alerted = listOf(url(7))) {
            gitHub.enqueuePullRequest(pullRequestJson(number = 7))

            awaitNumbers(7, 1)
            assertNoneClosed()
        }

    @Test
    fun `one with an alert which is in the list isn't asked about`() =
        withStore(list(1), alerted = listOf("https://github.com/NVOR-Labs/devi/pull/1", "https://example.com/1")) {
            awaitNumbers(1)
            gitHub.awaitRequest()

            delay(500.milliseconds)

            assertFails { gitHub.takeRequest() }
        }

    @Test
    fun `a failed lookup tells nothing, and is made again after the next list`() =
        withStore(list(1), alerted = listOf(url(7))) {
            gitHub.enqueue(MockResponse.Builder().statusCode(500).build())
            awaitNumbers(1)
            repeat(2) { gitHub.awaitRequest() }
            assertNoneClosed()

            gitHub.enqueueSearchResult(list(1))
            gitHub.enqueuePullRequest(pullRequestJson(number = 7, state = "MERGED"))
            refresh(Change.All)

            assertEquals(one(7), nextClosed())
        }

    @Test
    fun `closed pull requests the search still returns are left out`() =
        withStore("${pullRequestJson(1, state = "MERGED")}, ${pullRequestJson(2)}") {
            awaitNumbers(2)
        }

    @Test
    fun `a burst of changes to one pull request is one fetch`() =
        withStore(list(1)) {
            awaitNumbers(1)
            gitHub.awaitRequest()

            gitHub.enqueuePullRequest(pullRequestJson(number = 2))
            repeat(5) { refresh(one(2)) }

            awaitNumbers(2, 1)
            gitHub.awaitRequest()
            delay(500.milliseconds)
            assertFails { gitHub.takeRequest() }
        }

    @Test
    fun `the list is fetched before the single pull requests`() =
        withStore(list(1)) {
            awaitNumbers(1)

            gitHub.enqueueSearchResult(list(1))
            gitHub.enqueuePullRequest(pullRequestJson(number = 2))
            refresh(one(2))
            refresh(Change.All)

            awaitNumbers(2, 1)
        }

    @Test
    fun `an unknown mergeable state is fetched again`() =
        withStore(list(1)) {
            awaitNumbers(1)

            gitHub.enqueuePullRequest(pullRequestJson(number = 1, mergeable = "UNKNOWN"))
            gitHub.enqueuePullRequest(pullRequestJson(number = 1, mergeable = "CONFLICTING"))
            refresh(one(1))

            withTimeout(10.seconds) {
                pullRequests.first { it.singleOrNull()?.mergeableState == PullRequestMergeableState.CONFLICTING }
            }
        }

    @Test
    fun `an unknown merge state status is fetched again`() =
        withStore(list(1)) {
            awaitNumbers(1)

            gitHub.enqueuePullRequest(pullRequestJson(number = 1, mergeStateStatus = "UNKNOWN"))
            gitHub.enqueuePullRequest(pullRequestJson(number = 1, mergeStateStatus = "BLOCKED"))
            refresh(one(1))

            withTimeout(10.seconds) {
                pullRequests.first { it.singleOrNull()?.mergeStateStatus == PullRequestMergeStateStatus.BLOCKED }
            }
        }

    @Test
    fun `an unknown mergeable state is fetched again only three times`() =
        withStore(pullRequestJson(1, mergeable = "UNKNOWN")) {
            repeat(3) { gitHub.enqueueSearchResult(pullRequestJson(1, mergeable = "UNKNOWN")) }

            repeat(4) { gitHub.awaitRequest() }
            delay(500.milliseconds)

            assertFails { gitHub.takeRequest() }
        }

    @Test
    fun `a failed fetch keeps the list`() =
        withStore(list(1)) {
            awaitNumbers(1)

            gitHub.enqueue(MockResponse.Builder().statusCode(500).build())
            refresh(one(1))
            gitHub.awaitRequest()
            gitHub.awaitRequest()
            gitHub.enqueuePullRequest(pullRequestJson(number = 2))
            refresh(one(2))

            awaitNumbers(2, 1)
        }

    private fun list(vararg numbers: Int) = numbers.joinToString { pullRequestJson(it) }

    private suspend fun PullRequestStore.awaitNumbers(vararg numbers: Int) {
        withTimeout(10.seconds) { pullRequests.first { prs -> prs.map { it.number } == numbers.toList() } }
    }

    /**
     * Runs [block] against a running store whose first search returns [initial].
     *
     * @param alerted the URLs of the pull requests which have a notification
     */
    private fun withStore(
        initial: String,
        alerted: List<String> = emptyList(),
        block: suspend PullRequestStore.() -> Unit,
    ) = runBlocking {
        gitHub.enqueueSearchResult(initial)
        gitHubApolloClient("test-token", gitHub.url()).use { apolloClient ->
            val store =
                PullRequestStore(
                    GitHubClient(apolloClient),
                    refreshInterval = 1.hours,
                    coalesceDelay = 100.milliseconds,
                    retryDelay = 100.milliseconds,
                    alerted = { alerted },
                    closed = { closed.trySend(it) },
                )
            val running = launch { store.run() }
            try {
                store.block()
            } finally {
                running.cancelAndJoin()
                gitHub.close()
            }
        }
    }
}
