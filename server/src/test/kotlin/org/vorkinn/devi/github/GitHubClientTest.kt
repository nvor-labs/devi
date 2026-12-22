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
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.vorkinn.devi.github.graphql.GetPullRequestQuery
import org.vorkinn.devi.github.graphql.builder.*
import org.vorkinn.devi.github.graphql.type.MergeStateStatus
import org.vorkinn.devi.github.graphql.type.MergeableState
import org.vorkinn.devi.github.graphql.type.PullRequestState as ApolloPullRequestState
import org.vorkinn.devi.github.graphql.type.StatusState

class GitHubClientTest {

    val mockServer = MockServer()

    @AfterTest fun closeServer() = mockServer.close()

    @Test
    fun `server error throws`() = runTest {
        mockServer.enqueue(MockResponse.Builder().body("Internal server error").statusCode(500).build())
        val error = assertFailsWith<ApolloHttpException> { getPullRequest() }
        assertEquals(500, error.statusCode)
    }

    @Test
    fun `missing pull request returns null`() = runTest {
        mockServer.enqueueJson(
            """
            {
              "data": { "repository": { "pullRequest": null } },
              "errors": [{
                "type": "NOT_FOUND",
                "path": ["repository", "pullRequest"],
                "message": "Could not resolve to a PullRequest with the number of 1."
              }]
            }
        """
        )
        assertNull(getPullRequest())
    }

    @Test
    fun `GraphQL error other than not found throws`() = runTest {
        mockServer.enqueueJson(
            """
            {
              "data": { "repository": null },
              "errors": [{
                "type": "FORBIDDEN",
                "path": ["repository"],
                "message": "Resource not accessible by personal access token"
              }]
            }
        """
        )
        val error = assertFailsWith<ApolloGraphQLException> { getPullRequest() }
        assertEquals("Resource not accessible by personal access token", error.error.message)
    }

    @Test
    fun `each pull request says which repository it is in and how to ask for it`() = runTest {
        mockServer.enqueueSearchResult(pullRequestJson(number = 7, mergeStateStatus = "BLOCKED"))
        val pr = getOpenPullRequests().single()
        assertEquals("PR_7", pr.id)
        assertEquals("nvor-labs/devi", pr.repo)
        assertEquals("0123456789abcdef0123456789abcdef01234567", pr.headRefOid)
        assertEquals(PullRequestMergeStateStatus.BLOCKED, pr.mergeStateStatus)
    }

    @Test
    fun `every merge state status is mapped`() {
        val mapped =
            MergeStateStatus.knownEntries.map { status ->
                val data = prData(mergeStateStatus = status)
                data.repository!!.pullRequest!!.pullRequestFields.toPullRequest().mergeStateStatus.name
            }
        assertEquals(MergeStateStatus.knownEntries.map { it.rawValue }, mapped)
    }

    @Test
    fun `timestamps are parsed`() = runTest {
        mockServer.enqueueJson(
            """
            {
              "data": {
                "repository": {
                  "pullRequest": {
                    "__typename": "PullRequest",
                    "id": "PR_1",
                    "repository": { "nameWithOwner": "nvor-labs/devi" },
                    "number": 1,
                    "title": "Add webhooks",
                    "url": "https://github.com/nvor-labs/devi/pull/1",
                    "author": { "login": "nvorkinn" },
                    "state": "OPEN",
                    "isDraft": false,
                    "baseRefName": "main",
                    "headRefName": "feature/add-webhooks",
                    "headRefOid": "0123456789abcdef0123456789abcdef01234567",
                    "statusCheckRollup": null,
                    "mergeable": "MERGEABLE",
                    "mergeStateStatus": "CLEAN",
                    "autoMergeRequest": { "enabledAt": "2026-01-02T03:04:05Z" },
                    "viewerCanEnableAutoMerge": true,
                    "updatedAt": "2026-02-03T04:05:06Z"
                  }
                }
              }
            }
        """
        )
        val pr = getPullRequest()!!
        assertEquals(Instant.parse("2026-01-02T03:04:05Z"), pr.autoMergeRequestEnabledAt)
        assertEquals(Instant.parse("2026-02-03T04:05:06Z"), pr.updatedAt)
    }

    @Test
    fun `requests are authenticated with the token`() = runTest {
        mockServer.enqueueSearchResult("")
        gitHubApolloClient("test-token", mockServer.url()).use { GitHubClient(it).getOpenPullRequests() }
        val headers = mockServer.awaitRequest().headers.mapKeys { it.key.lowercase() }
        assertEquals("Bearer test-token", headers["authorization"])
    }

    @Test
    fun `open pull requests are searched for in the organization`() = runTest {
        mockServer.enqueueSearchResult("")
        getOpenPullRequests()
        val variables =
            Json.parseToJsonElement(mockServer.awaitRequest().body.utf8()).jsonObject.getValue("variables").jsonObject
        assertEquals("is:pr is:open org:nvor-labs", variables.getValue("query").jsonPrimitive.content)
    }

    @Test
    fun `open pull requests keep their order and skip results that are not pull requests`() = runTest {
        mockServer.enqueueSearchResult(
            """
            ${pullRequestJson(number = 2, isDraft = true)},
            null,
            { "__typename": "Issue" },
            ${pullRequestJson(number = 1, isDraft = false)}
        """
        )
        assertEquals(
            listOf(2 to PullRequestState.DRAFT, 1 to PullRequestState.OPEN),
            getOpenPullRequests().map { it.number to it.state },
        )
    }

    @Test
    fun `server error while listing open pull requests throws`() = runTest {
        mockServer.enqueue(MockResponse.Builder().statusCode(500).build())
        val error = assertFailsWith<ApolloHttpException> { getOpenPullRequests() }
        assertEquals(500, error.statusCode)
    }

    @Test
    fun `GraphQL error while listing open pull requests throws even with partial data`() = runTest {
        mockServer.enqueueJson(
            """
            {
              "data": { "search": { "nodes": [${pullRequestJson(number = 1, isDraft = false)}] } },
              "errors": [{ "type": "RATE_LIMITED", "message": "API rate limit exceeded" }]
            }
        """
        )
        val error = assertFailsWith<ApolloGraphQLException> { getOpenPullRequests() }
        assertEquals("API rate limit exceeded", error.error.message)
    }

    @Test
    fun `pull request survives a JSON round trip`() {
        val pr = prData().repository!!.pullRequest!!.pullRequestFields.toPullRequest()
        assertEquals(pr, Json.decodeFromString<PullRequest>(Json.encodeToString(pr)))
    }

    @Test
    fun `draft maps to draft`() {
        val data = prData(ApolloPullRequestState.OPEN, true)
        val pr = data.repository!!.pullRequest!!.pullRequestFields.toPullRequest()
        assertEquals(PullRequestState.DRAFT, pr.state)
    }

    @Test
    fun `merged maps to merged even if in draft`() {
        val data = prData(ApolloPullRequestState.MERGED, true)
        val pr = data.repository!!.pullRequest!!.pullRequestFields.toPullRequest()
        assertEquals(PullRequestState.MERGED, pr.state)
    }

    @Test
    fun `closed maps to closed even if in draft`() {
        val data = prData(ApolloPullRequestState.CLOSED, true)
        val pr = data.repository!!.pullRequest!!.pullRequestFields.toPullRequest()
        assertEquals(PullRequestState.CLOSED, pr.state)
    }

    @Test
    fun `open maps to open`() {
        val data = prData(ApolloPullRequestState.OPEN, false)
        val pr = data.repository!!.pullRequest!!.pullRequestFields.toPullRequest()
        assertEquals(PullRequestState.OPEN, pr.state)
    }

    private suspend fun getPullRequest(): PullRequest? =
        ApolloClient.Builder().serverUrl(mockServer.url()).build().use { apolloClient ->
            GitHubClient(apolloClient).getPullRequest("nvor-labs", "devi", 1)
        }

    private suspend fun getOpenPullRequests(): List<PullRequest> =
        ApolloClient.Builder().serverUrl(mockServer.url()).build().use { apolloClient ->
            GitHubClient(apolloClient).getOpenPullRequests()
        }

    private fun prData(
        state: ApolloPullRequestState = ApolloPullRequestState.OPEN,
        isDraft: Boolean = false,
        mergeStateStatus: MergeStateStatus = MergeStateStatus.CLEAN,
    ) = GetPullRequestQuery.Data {
        repository = buildRepository {
            pullRequest = buildPullRequest {
                this.id = "PR_1"
                this.repository = buildRepository { nameWithOwner = "nvor-labs/devi" }
                this.number = 1
                this.title = "Add webhooks"
                this.url = "https://github.com/nvor-labs/devi/pull/1"
                this.state = state
                this.isDraft = isDraft
                this.baseRefName = "main"
                this.headRefName = "feature/add-webhooks"
                this.headRefOid = "0123456789abcdef0123456789abcdef01234567"
                this.author = buildUser { login = "nvorkinn" }
                this.statusCheckRollup = buildStatusCheckRollup { this.state = StatusState.SUCCESS }
                this.mergeable = MergeableState.MERGEABLE
                this.mergeStateStatus = mergeStateStatus
                this.autoMergeRequest = null
                this.viewerCanEnableAutoMerge = true
                this.updatedAt = Instant.DISTANT_PAST
            }
        }
    }
}
