package org.vorkinn.devi.github

import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.awaitRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val HEAD = "0123456789abcdef0123456789abcdef01234567"

class GitHubMergeTest {

    private val mockServer = MockServer()
    private val whenGreen = pullRequestJson(number = 1, checks = "PENDING", mergeStateStatus = "BLOCKED")

    @AfterTest fun closeServer() = mockServer.close()

    @Test
    fun `a clean pull request is squashed at the commit the user saw`() = runTest {
        mockServer.enqueueMergeTarget(pullRequestJson(number = 1))
        mockServer.enqueueMutationSuccess("mergePullRequest")

        assertEquals(MergeResult.Merged, merge())

        val query = request()
        assertEquals("GetPullRequestToMerge", query.operation)
        assertEquals(mapOf("id" to "PR_1"), query.variables)
        val mutation = request()
        assertEquals("MergePullRequest", mutation.operation)
        assertEquals(mapOf("id" to "PR_1", "headRefOid" to HEAD, "method" to "SQUASH"), mutation.variables)
        assertNoMoreRequests()
    }

    @Test
    fun `running checks turn on auto-merge for the commit the user saw`() = runTest {
        mockServer.enqueueMergeTarget(whenGreen)
        mockServer.enqueueMutationSuccess("enablePullRequestAutoMerge")

        assertEquals(MergeResult.AutoMergeEnabled, merge())

        request()
        val mutation = request()
        assertEquals("EnablePullRequestAutoMerge", mutation.operation)
        assertEquals(mapOf("id" to "PR_1", "headRefOid" to HEAD, "method" to "SQUASH"), mutation.variables)
        assertNoMoreRequests()
    }

    @Test
    fun `without squashing it merges with a merge commit`() = assertMethod("MERGE", allowed = setOf("MERGE", "REBASE"))

    @Test fun `a repository which only rebases is rebased`() = assertMethod("REBASE", allowed = setOf("REBASE"))

    @Test
    fun `a repository which allows no merge method is refused`() = runTest {
        mockServer.enqueueMergeTarget(pullRequestJson(number = 1, mergeMethods = emptySet()))

        assertEquals(MergeResult.Refused("The repository doesn't allow any way of merging"), merge())

        request()
        assertNoMoreRequests()
    }

    @Test
    fun `a pull request which can't be merged now is left alone`() = runTest {
        mockServer.enqueueMergeTarget(pullRequestJson(number = 1, checks = "FAILURE", mergeStateStatus = "UNSTABLE"))

        assertEquals(MergeResult.Refused("Checks are failing"), merge())

        request()
        assertNoMoreRequests()
    }

    @Test
    fun `commits pushed since the user looked are not merged`() = runTest {
        mockServer.enqueueMergeTarget(pullRequestJson(number = 1))

        assertEquals(
            MergeResult.Refused("Commits have been pushed since you looked, so check them first"),
            merge(headRefOid = "f".repeat(40)),
        )

        request()
        assertNoMoreRequests()
    }

    @Test
    fun `GitHub's refusal to merge comes back with its message`() = runTest {
        mockServer.enqueueMergeTarget(pullRequestJson(number = 1))
        mockServer.enqueueMutationError("mergePullRequest", "Head branch was modified. Review and try the merge again.")

        assertEquals(MergeResult.Refused("Head branch was modified. Review and try the merge again."), merge())
    }

    @Test
    fun `GitHub's refusal to turn on auto-merge comes back with its message`() = runTest {
        mockServer.enqueueMergeTarget(whenGreen)
        mockServer.enqueueMutationError("enablePullRequestAutoMerge", "Pull request is in unstable status")

        assertEquals(MergeResult.Refused("Pull request is in unstable status"), merge())
    }

    @Test
    fun `a pull request GitHub can't find comes back with its message`() = runTest {
        mockServer.enqueueJson(
            """
            {
              "data": { "node": null },
              "errors": [{ "type": "NOT_FOUND", "path": ["node"], "message": "Could not resolve to a node" }]
            }
        """
        )

        assertEquals(MergeResult.Refused("Could not resolve to a node"), merge())

        request()
        assertNoMoreRequests()
    }

    @Test
    fun `an ID which isn't a pull request's is refused`() = runTest {
        mockServer.enqueueMergeTarget("""{ "__typename": "Issue" }""")

        assertEquals(MergeResult.Refused("There's no such pull request"), merge())

        request()
        assertNoMoreRequests()
    }

    @Test
    fun `a failure to read the pull request is refused`() = runTest {
        mockServer.enqueue(MockResponse.Builder().statusCode(500).build())

        assertEquals(MergeResult.Refused("Couldn't read the pull request from GitHub"), merge())

        request()
        assertNoMoreRequests()
    }

    @Test
    fun `no answer to a merge is not taken to mean it didn't happen`() = runTest {
        mockServer.enqueueMergeTarget(pullRequestJson(number = 1))
        mockServer.enqueue(MockResponse.Builder().statusCode(502).build())

        assertEquals(
            MergeResult.Refused("GitHub didn't confirm it, so check the pull request before trying again"),
            merge(),
        )

        // Sent once: asking again could merge something twice over.
        request()
        request()
        assertNoMoreRequests()
    }

    private fun assertMethod(expected: String, allowed: Set<String>) = runTest {
        mockServer.enqueueMergeTarget(pullRequestJson(number = 1, mergeMethods = allowed))
        mockServer.enqueueMutationSuccess("mergePullRequest")

        assertEquals(MergeResult.Merged, merge())

        request()
        assertEquals(expected, request().variables["method"])
    }

    private suspend fun merge(headRefOid: String = HEAD): MergeResult =
        gitHubApolloClient("test-token", mockServer.url()).use {
            GitHubServiceImpl(MutableStateFlow(emptyList()), GitHubClient(it)).merge("PR_1", headRefOid)
        }

    private class Request(body: JsonObject) {
        val operation = body.getValue("operationName").jsonPrimitive.content
        val variables = body.getValue("variables").jsonObject.mapValues { it.value.jsonPrimitive.content }
    }

    private suspend fun request() = Request(Json.parseToJsonElement(mockServer.awaitRequest().body.utf8()).jsonObject)

    private fun assertNoMoreRequests() {
        assertFails { mockServer.takeRequest() }
    }
}
