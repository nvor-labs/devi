package org.vorkinn.devi.github

import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.awaitRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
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

    private fun one(number: Int) = Change.One("nvor-labs", "devi", number)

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

    /** Runs [block] against a running store whose first search returns [initial]. */
    private fun withStore(initial: String, block: suspend PullRequestStore.() -> Unit) = runBlocking {
        gitHub.enqueueSearchResult(initial)
        gitHubApolloClient("test-token", gitHub.url()).use { apolloClient ->
            val store =
                PullRequestStore(
                    GitHubClient(apolloClient),
                    refreshInterval = 1.hours,
                    coalesceDelay = 100.milliseconds,
                    retryDelay = 100.milliseconds,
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
