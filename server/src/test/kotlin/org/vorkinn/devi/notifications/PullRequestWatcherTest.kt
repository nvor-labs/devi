package org.vorkinn.devi.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import org.vorkinn.devi.github.MergeAction
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheckState
import org.vorkinn.devi.github.PullRequestCheckState.ERROR
import org.vorkinn.devi.github.PullRequestCheckState.FAILURE
import org.vorkinn.devi.github.PullRequestCheckState.PENDING
import org.vorkinn.devi.github.PullRequestCheckState.SUCCESS
import org.vorkinn.devi.github.PullRequestMergeStateStatus
import org.vorkinn.devi.github.PullRequestMergeableState
import org.vorkinn.devi.github.PullRequestMergeableState.CONFLICTING
import org.vorkinn.devi.github.PullRequestMergeableState.MERGEABLE
import org.vorkinn.devi.github.PullRequestMergeableState.UNKNOWN
import org.vorkinn.devi.github.PullRequestState

class PullRequestWatcherTest {

    private val watcher = PullRequestWatcher()

    private fun pr(
        number: Int = 1,
        checks: PullRequestCheckState? = PENDING,
        mergeable: PullRequestMergeableState = MERGEABLE,
        state: PullRequestState = PullRequestState.OPEN,
        autoMerge: Boolean = false,
    ) =
        PullRequest(
            id = "PR_$number",
            repo = "nvor-labs/devi",
            number = number,
            title = "Add webhooks",
            url = "https://github.com/nvor-labs/devi/pull/$number",
            author = null,
            state = state,
            baseRefName = "main",
            headRefName = "feature/add-webhooks",
            headRefOid = "0123456789abcdef0123456789abcdef01234567",
            statusCheckRollupState = checks,
            mergeableState = mergeable,
            mergeStateStatus = PullRequestMergeStateStatus.CLEAN,
            autoMergeRequestEnabledAt = Instant.parse("2026-01-02T03:04:05Z").takeIf { autoMerge },
            viewerCanEnableAutoMerge = true,
            mergeAction = MergeAction.Merge,
            updatedAt = Instant.parse("2026-01-02T03:04:06Z"),
        )

    private fun titles(vararg prs: PullRequest) = watcher.list(prs.toList()).map { it.title }

    @Test
    fun `the first list sends nothing`() {
        assertEquals(emptyList(), titles(pr(1, FAILURE), pr(2, SUCCESS), pr(3, mergeable = CONFLICTING)))
    }

    @Test
    fun `failed checks are told once, and again after another run`() {
        titles(pr())

        assertEquals(listOf("Checks failed"), titles(pr(checks = FAILURE)))
        assertEquals(emptyList(), titles(pr(checks = ERROR)))
        assertEquals(emptyList(), titles(pr(checks = PENDING)))
        assertEquals(listOf("Checks failed"), titles(pr(checks = FAILURE)))
    }

    @Test
    fun `a notification names the pull request and links to it`() {
        titles(pr())

        assertEquals(
            listOf(
                Notification(
                    "Checks failed",
                    "devi#1: Add webhooks",
                    Subject.PullRequest("https://github.com/nvor-labs/devi/pull/1"),
                )
            ),
            watcher.list(listOf(pr(checks = FAILURE))),
        )
    }

    @Test
    fun `a merge conflict is told once, whatever GitHub doesn't know in between`() {
        titles(pr())

        assertEquals(listOf("Merge conflict"), titles(pr(mergeable = CONFLICTING)))
        assertEquals(emptyList(), titles(pr(mergeable = UNKNOWN)))
        assertEquals(emptyList(), titles(pr(mergeable = CONFLICTING)))
    }

    @Test
    fun `passed checks and no conflict are ready to merge`() {
        titles(pr())

        assertEquals(emptyList(), titles(pr(checks = SUCCESS, mergeable = UNKNOWN)))
        assertEquals(listOf("Ready to merge"), titles(pr(checks = SUCCESS)))
        assertEquals(emptyList(), titles(pr(checks = SUCCESS, mergeable = UNKNOWN)))
        assertEquals(emptyList(), titles(pr(checks = SUCCESS)))
    }

    @Test
    fun `ready again after a new run, even while GitHub doesn't know whether it can be merged`() {
        titles(pr())
        titles(pr(checks = SUCCESS))

        assertEquals(emptyList(), titles(pr(checks = PENDING, mergeable = UNKNOWN)))
        assertEquals(listOf("Ready to merge"), titles(pr(checks = SUCCESS)))
    }

    @Test
    fun `drafts, auto-merge and pull requests without checks aren't ready to merge`() {
        titles()

        assertEquals(
            emptyList(),
            titles(
                pr(1, SUCCESS, state = PullRequestState.DRAFT),
                pr(2, SUCCESS, autoMerge = true),
                pr(3, checks = null),
            ),
        )
    }

    @Test
    fun `failed checks are told while GitHub doesn't know whether it can be merged`() {
        titles(pr())

        assertEquals(listOf("Checks failed"), titles(pr(checks = FAILURE, mergeable = UNKNOWN)))
    }

    @Test
    fun `what was unknown at the start is no news when it's found out`() {
        titles(pr(1, SUCCESS, mergeable = UNKNOWN), pr(2, mergeable = UNKNOWN))

        assertEquals(emptyList(), titles(pr(1, SUCCESS), pr(2, mergeable = CONFLICTING)))
    }

    @Test
    fun `a pull request opened later is news`() {
        titles()

        assertEquals(emptyList(), titles(pr(mergeable = UNKNOWN)))
        assertEquals(listOf("Merge conflict"), titles(pr(mergeable = CONFLICTING)))
    }

    @Test
    fun `a pull request which one search leaves out isn't news when it's back`() {
        titles(pr(checks = FAILURE))
        titles()

        assertEquals(emptyList(), titles(pr(checks = FAILURE)))
    }

    @Test
    fun `a single pull request says nothing until there has been a list`() {
        assertEquals(emptyList(), watcher.one(pr(checks = FAILURE)))
        assertEquals(emptyList(), titles(pr(checks = FAILURE)))
        assertEquals(
            listOf("Merge conflict"),
            watcher.one(pr(checks = FAILURE, mergeable = CONFLICTING)).map { it.title },
        )
    }
}
