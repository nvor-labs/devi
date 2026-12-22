package org.vorkinn.devi.github

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.exception.ApolloGraphQLException
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.awaitRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.vorkinn.devi.github.PullRequestCheckStatus.FAILURE
import org.vorkinn.devi.github.PullRequestCheckStatus.NEUTRAL
import org.vorkinn.devi.github.PullRequestCheckStatus.PENDING
import org.vorkinn.devi.github.PullRequestCheckStatus.SUCCESS

class PullRequestDetailQueryTest {

    private val mockServer = MockServer()

    @AfterTest fun closeServer() = mockServer.close()

    @Test
    fun `the pull request is asked for by its node id`() = runTest {
        mockServer.enqueueNode(pullRequestDetailJson(number = 7))
        getDetail("PR_7")
        val variables =
            Json.parseToJsonElement(mockServer.awaitRequest().body.utf8()).jsonObject.getValue("variables").jsonObject
        assertEquals("PR_7", variables.getValue("id").jsonPrimitive.content)
    }

    @Test
    fun `maps the pull request with its description and size`() = runTest {
        mockServer.enqueueNode(pullRequestDetailJson(number = 7, body = "Adds webhooks."))
        val detail = getDetail("PR_7")
        assertEquals("PR_7", detail.pullRequest.id)
        assertEquals("nvor-labs/devi", detail.pullRequest.repo)
        assertEquals("Add webhooks", detail.pullRequest.title)
        assertEquals(PullRequestMergeStateStatus.CLEAN, detail.pullRequest.mergeStateStatus)
        assertEquals("Adds webhooks.", detail.body)
        assertEquals(12, detail.additions)
        assertEquals(3, detail.deletions)
        assertEquals(4, detail.changedFiles)
    }

    @Test
    fun `lists check runs and commit statuses in the order GitHub gives them`() = runTest {
        mockServer.enqueueNode(
            pullRequestDetailJson(
                number = 7,
                checks =
                    listOf(
                        checkRunJson("server", url = "https://github.com/nvor-labs/devi/actions/runs/1"),
                        statusContextJson("ci/legacy", "PENDING", url = "https://ci.example.com/2"),
                        checkRunJson("lint"),
                    ),
            )
        )
        assertEquals(
            listOf(
                PullRequestCheck("server", SUCCESS, "https://github.com/nvor-labs/devi/actions/runs/1"),
                PullRequestCheck("ci/legacy", PENDING, "https://ci.example.com/2"),
                PullRequestCheck("lint", SUCCESS, null),
            ),
            getDetail("PR_7").checks,
        )
    }

    @Test
    fun `a check run is pending until it has completed, and then goes by its conclusion`() = runTest {
        val unfinished = listOf("REQUESTED", "QUEUED", "IN_PROGRESS", "WAITING", "PENDING").associateWith { PENDING }
        val conclusions =
            mapOf(
                "SUCCESS" to SUCCESS,
                "NEUTRAL" to NEUTRAL,
                "SKIPPED" to NEUTRAL,
                "FAILURE" to FAILURE,
                "TIMED_OUT" to FAILURE,
                "CANCELLED" to FAILURE,
                "ACTION_REQUIRED" to FAILURE,
                "STARTUP_FAILURE" to FAILURE,
                "STALE" to FAILURE,
            )
        mockServer.enqueueNode(
            pullRequestDetailJson(
                number = 7,
                checks =
                    unfinished.keys.map { checkRunJson(it, status = it, conclusion = null) } +
                        conclusions.keys.map { checkRunJson(it, conclusion = it) },
            )
        )
        assertEquals(unfinished + conclusions, getDetail("PR_7").checks.associate { it.name to it.status })
    }

    @Test
    fun `every state of a commit status is mapped`() = runTest {
        val states =
            mapOf(
                "EXPECTED" to PENDING,
                "PENDING" to PENDING,
                "SUCCESS" to SUCCESS,
                "FAILURE" to FAILURE,
                "ERROR" to FAILURE,
            )
        mockServer.enqueueNode(
            pullRequestDetailJson(number = 7, checks = states.keys.map { statusContextJson(it, it) })
        )
        assertEquals(states, getDetail("PR_7").checks.associate { it.name to it.status })
    }

    @Test
    fun `a commit without checks has none`() = runTest {
        mockServer.enqueueNode(pullRequestDetailJson(number = 7))
        assertEquals(emptyList(), getDetail("PR_7").checks)
    }

    @Test
    fun `an id which is no pull request throws`() = runTest {
        mockServer.enqueueNode("""{ "__typename": "Issue" }""")
        assertFailsWith<IllegalArgumentException> { getDetail("I_1") }
    }

    @Test
    fun `a GraphQL error throws`() = runTest {
        mockServer.enqueueJson(
            """
            {
              "data": { "node": null },
              "errors": [{ "type": "NOT_FOUND", "message": "Could not resolve to a node with the global id of 'x'." }]
            }
        """
        )
        assertFailsWith<ApolloGraphQLException> { getDetail("x") }
    }

    @Test
    fun `a server error throws`() = runTest {
        mockServer.enqueue(MockResponse.Builder().statusCode(500).build())
        assertFailsWith<ApolloHttpException> { getDetail("PR_7") }
    }

    private suspend fun getDetail(id: String): PullRequestDetail =
        ApolloClient.Builder().serverUrl(mockServer.url()).build().use { GitHubClient(it).getPullRequestDetail(id) }
}
