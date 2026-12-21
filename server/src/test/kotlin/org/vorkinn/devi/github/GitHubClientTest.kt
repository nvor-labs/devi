package org.vorkinn.devi.github

import com.apollographql.apollo.ApolloClient
import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import kotlinx.coroutines.test.runTest
import org.vorkinn.devi.github.graphql.GetPullRequestQuery
import org.vorkinn.devi.github.graphql.builder.*
import org.vorkinn.devi.github.graphql.type.MergeableState
import org.vorkinn.devi.github.graphql.type.StatusState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.vorkinn.devi.github.graphql.type.PullRequestState as ApolloPullRequestState

class GitHubClientTest {

    val mockServer = MockServer()

    @Test
    fun getPullRequest() = runTest {
        val apolloClient = ApolloClient.Builder().serverUrl(mockServer.url()).build()
        mockServer.enqueue(MockResponse.Builder()
            .body("Internal server error")
            .statusCode(500)
            .headers(mapOf("X-Test" to "true"))
            .delayMillis(1000L)
            .build())
        val client = GitHubClient(apolloClient)
        val response = client.getPullRequest("nvorkinn", "nvor-labs/devi", 1)
        assertNull(response)
    }

    @Test
    fun `draft maps to draft`() {
        val data = prData(ApolloPullRequestState.OPEN, true)
        val pr = data.repository!!.pullRequest!!.toPullRequest()
        assertEquals(PullRequestState.DRAFT, pr.state)
    }

    @Test
    fun `merged maps to merged even if in draft`() {
        val data = prData(ApolloPullRequestState.MERGED, true)
        val pr = data.repository!!.pullRequest!!.toPullRequest()
        assertEquals(PullRequestState.MERGED, pr.state)
    }

    @Test
    fun `closed maps to closed even if in draft`() {
        val data = prData(ApolloPullRequestState.CLOSED, true)
        val pr = data.repository!!.pullRequest!!.toPullRequest()
        assertEquals(PullRequestState.CLOSED, pr.state)
    }

    @Test
    fun `open maps to open`() {
        val data = prData(ApolloPullRequestState.OPEN, false)
        val pr = data.repository!!.pullRequest!!.toPullRequest()
        assertEquals(PullRequestState.OPEN, pr.state)
    }

    private fun prData(
        state: ApolloPullRequestState = ApolloPullRequestState.OPEN,
        isDraft: Boolean = false,
    ) = GetPullRequestQuery.Data {
        repository = buildRepository {
            pullRequest = buildPullRequest {
                this.number = 1
                this.title = "Add webhooks"
                this.url = "https://github.com/nvor-labs/devi/pull/1"
                this.state = state
                this.isDraft = isDraft
                this.baseRefName = "main"
                this.headRefName = "feature/add-webhooks"
                this.author = buildUser { login = "nvorkinn" }
                this.statusCheckRollup = buildStatusCheckRollup { this.state = StatusState.SUCCESS }
                this.mergeable = MergeableState.MERGEABLE
                this.autoMergeRequest = null
                this.viewerCanEnableAutoMerge = true
                this.updatedAt = kotlinx.datetime.Instant.DISTANT_PAST
            }
        }
    }
}