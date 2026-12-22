package org.vorkinn.devi.github

import com.apollographql.mockserver.MockServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/** What the server offers to do with a pull request, going by what GitHub says about it. */
class MergeActionTest {

    private val mergeWhenGreen = MergeAction.MergeWhenGreen
    private val conversations =
        MergeAction.Disabled("The rules of main don't allow it yet, such as a required review or an open conversation")

    @Test fun `clean merges`() = assertAction(MergeAction.Merge, pullRequestJson(number = 1))

    @Test
    fun `clean without any checks merges`() =
        assertAction(MergeAction.Merge, pullRequestJson(number = 1, checks = null))

    @Test
    fun `auto-merge which is already on will merge it`() =
        assertAction(disabled("Merges when green"), pullRequestJson(number = 1, autoMergeEnabled = true))

    @Test
    fun `a draft can't be merged`() =
        assertAction(
            disabled("It's a draft"),
            pullRequestJson(number = 1, isDraft = true, mergeStateStatus = "DRAFT"),
        )

    @Test
    fun `a draft can't be merged even if GitHub calls it clean`() =
        assertAction(disabled("It's a draft"), pullRequestJson(number = 1, isDraft = true))

    @Test
    fun `a pull request which is no longer open can't be merged`() {
        assertAction(disabled("It's already merged"), pullRequestJson(number = 1, state = "MERGED"))
        assertAction(disabled("It's closed"), pullRequestJson(number = 1, state = "CLOSED"))
    }

    @Test
    fun `a conflict can't be merged`() =
        assertAction(disabled("It conflicts with main"), pullRequestJson(number = 1, mergeStateStatus = "DIRTY"))

    @Test
    fun `a conflict GitHub has only reported as not mergeable can't be merged`() =
        assertAction(disabled("It conflicts with main"), pullRequestJson(number = 1, mergeable = "CONFLICTING"))

    @Test
    fun `failing checks can't be merged`() {
        for (checks in listOf("FAILURE", "ERROR")) {
            for (status in listOf("CLEAN", "BLOCKED", "UNSTABLE")) {
                assertAction(
                    disabled("Checks are failing"),
                    pullRequestJson(number = 1, checks = checks, mergeStateStatus = status),
                )
            }
        }
    }

    @Test
    fun `blocked or unstable with checks still running merges when green`() {
        for (checks in listOf("PENDING", "EXPECTED")) {
            for (status in listOf("BLOCKED", "UNSTABLE")) {
                assertAction(mergeWhenGreen, pullRequestJson(number = 1, checks = checks, mergeStateStatus = status))
            }
        }
    }

    @Test
    fun `running checks can't be waited for without permission to turn on auto-merge`() =
        assertAction(
            disabled("Checks are still running"),
            pullRequestJson(
                number = 1,
                checks = "PENDING",
                mergeStateStatus = "BLOCKED",
                viewerCanEnableAutoMerge = false,
            ),
        )

    @Test
    fun `blocked with every check green can't be merged`() {
        assertAction(conversations, pullRequestJson(number = 1, mergeStateStatus = "BLOCKED"))
        assertAction(conversations, pullRequestJson(number = 1, mergeStateStatus = "BLOCKED", checks = null))
    }

    @Test
    fun `unstable with no check still running can't be merged`() =
        assertAction(disabled("Not every check has passed"), pullRequestJson(number = 1, mergeStateStatus = "UNSTABLE"))

    @Test
    fun `behind, hooks and unknown can't be merged`() {
        assertAction(disabled("It's behind main"), pullRequestJson(number = 1, mergeStateStatus = "BEHIND"))
        assertAction(
            disabled("The repository has pre-receive hooks, so merge it on GitHub"),
            pullRequestJson(number = 1, mergeStateStatus = "HAS_HOOKS"),
        )
        assertAction(
            disabled("GitHub is still working out whether it can be merged"),
            pullRequestJson(number = 1, mergeStateStatus = "UNKNOWN"),
        )
    }

    private fun disabled(reason: String) = MergeAction.Disabled(reason)

    private fun assertAction(expected: MergeAction, node: String) = runTest {
        val pr =
            MockServer().use { mockServer ->
                mockServer.enqueueSearchResult(node)
                gitHubApolloClient("test-token", mockServer.url()).use { GitHubClient(it).getOpenPullRequests() }
            }
        assertEquals(expected, pr.single().mergeAction, node)
    }
}
