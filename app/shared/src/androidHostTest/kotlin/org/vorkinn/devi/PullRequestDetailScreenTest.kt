package org.vorkinn.devi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheck
import org.vorkinn.devi.github.PullRequestCheckStatus
import org.vorkinn.devi.github.PullRequestDetail
import org.vorkinn.devi.github.PullRequestMergeStateStatus
import org.vorkinn.devi.github.PullRequestState

@RunWith(RobolectricTestRunner::class)
class PullRequestDetailScreenTest {

    @get:Rule val compose = createComposeRule()

    private val webhooks = pullRequest(7, "Add webhooks").copy(author = "nvorkinn")

    private fun show(pr: PullRequest? = webhooks, detail: PullRequestDetail? = detailOf(webhooks)) {
        compose.setContent { PullRequestDetailScreen(pr, detail, failed = false, onBack = {}) }
    }

    @Test
    fun `shows which pull request it is, who wrote it, its branches and its size`() {
        show()

        compose.onNodeWithText("nvor-labs/devi #7").assertIsDisplayed()
        compose.onNodeWithText("Add webhooks").assertIsDisplayed()
        compose.onNodeWithText("by nvorkinn").assertIsDisplayed()
        compose.onNodeWithText("feature/7 → main").assertIsDisplayed()
        compose.onNodeWithText("+12 −3, 4 files").assertIsDisplayed()
    }

    @Test
    fun `counts a single file in the singular`() {
        show(detail = detailOf(webhooks).copy(additions = 1, deletions = 0, changedFiles = 1))

        compose.onNodeWithText("+1 −0, 1 file").assertIsDisplayed()
    }

    @Test
    fun `says in plain words whether it can be merged, for every merge state status`() {
        var status by mutableStateOf(PullRequestMergeStateStatus.CLEAN)
        compose.setContent {
            PullRequestDetailScreen(webhooks.copy(mergeStateStatus = status), null, failed = false, onBack = {})
        }
        val lines =
            mapOf(
                PullRequestMergeStateStatus.BEHIND to "Behind the base branch",
                PullRequestMergeStateStatus.BLOCKED to "Blocked from merging",
                PullRequestMergeStateStatus.CLEAN to "Ready to merge",
                PullRequestMergeStateStatus.DIRTY to "Has conflicts",
                PullRequestMergeStateStatus.DRAFT to "Draft, not ready to merge",
                PullRequestMergeStateStatus.HAS_HOOKS to "Ready to merge, with hooks to run",
                PullRequestMergeStateStatus.UNKNOWN to "Checking whether it can be merged",
                PullRequestMergeStateStatus.UNSTABLE to "Can be merged, but not all checks have passed",
            )

        assertEquals(PullRequestMergeStateStatus.entries.toSet(), lines.keys)
        for ((next, line) in lines) {
            status = next
            compose.onNodeWithText(line).assertIsDisplayed()
        }
    }

    @Test
    fun `says a draft is a draft whatever its merge state status reports`() {
        show(webhooks.copy(state = PullRequestState.DRAFT, mergeStateStatus = PullRequestMergeStateStatus.DIRTY), null)

        compose.onNodeWithText("Draft, not ready to merge").assertIsDisplayed()
        compose.onNodeWithText("Has conflicts").assertDoesNotExist()
    }

    @Test
    fun `says when it has been merged or closed meanwhile`() {
        var state by mutableStateOf(PullRequestState.MERGED)
        compose.setContent {
            PullRequestDetailScreen(webhooks.copy(state = state), null, failed = false, onBack = {})
        }

        compose.onNodeWithText("Merged").assertIsDisplayed()

        state = PullRequestState.CLOSED

        compose.onNodeWithText("Closed without merging").assertIsDisplayed()
    }

    @Test
    fun `shows each check with how it stands`() {
        show(
            detail =
                detailOf(
                    webhooks,
                    PullRequestCheck("server", PullRequestCheckStatus.SUCCESS, null),
                    PullRequestCheck("android", PullRequestCheckStatus.FAILURE, null),
                    PullRequestCheck("lint", PullRequestCheckStatus.PENDING, null),
                    PullRequestCheck("ios", PullRequestCheckStatus.NEUTRAL, null),
                )
        )

        val rows = mapOf("server" to "Passed", "android" to "Failed", "lint" to "Running", "ios" to "Skipped")
        for ((name, status) in rows) {
            compose.onNode(hasText(name) and hasContentDescription(status)).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun `tapping a check opens its page`() {
        val opened = mutableListOf<String>()
        val browser =
            object : UriHandler {
                override fun openUri(uri: String) {
                    opened += uri
                }
            }
        val check = PullRequestCheck("server", PullRequestCheckStatus.FAILURE, "https://ci.example.com/1")
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides browser) {
                PullRequestDetailScreen(webhooks, detailOf(webhooks, check), failed = false, onBack = {})
            }
        }

        compose.onNodeWithText("server").performScrollTo().performClick()

        assertEquals(listOf("https://ci.example.com/1"), opened)
    }

    @Test
    fun `a check without a page can't be tapped`() {
        show(detail = detailOf(webhooks, PullRequestCheck("server", PullRequestCheckStatus.SUCCESS, null)))

        compose.onNodeWithText("server").assertHasNoClickAction()
    }

    @Test
    fun `shows the description as it was written`() {
        show(detail = detailOf(webhooks, body = "## Why\n\n**Because**"))

        compose.onNodeWithText("## Why\n\n**Because**").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `says when there is no description and there are no checks`() {
        show(detail = detailOf(webhooks, body = ""))

        compose.onNodeWithText("No checks").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("No description").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `shows that it is loading, with what the list already knows`() {
        show(detail = null)

        compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
        compose.onNodeWithText("Add webhooks").assertIsDisplayed()
    }

    @Test
    fun `offers to try again when it couldn't be loaded`() {
        var retries = 0
        compose.setContent {
            PullRequestDetailScreen(webhooks, null, failed = true, onBack = {}, onRetry = { retries++ })
        }

        compose.onNodeWithText("Couldn't load the pull request").assertIsDisplayed()
        compose.onNodeWithContentDescription("Loading").assertDoesNotExist()
        compose.onNodeWithText("Try again").performClick()

        assertEquals(1, retries)
    }

    @Test
    fun `says when what it shows couldn't be refreshed`() {
        compose.setContent {
            PullRequestDetailScreen(webhooks, detailOf(webhooks), failed = true, onBack = {})
        }

        compose.onNodeWithText("Couldn't refresh, so this may be out of date").assertIsDisplayed()
        compose.onNodeWithText("+12 −3, 4 files").assertIsDisplayed()
    }

    @Test
    fun `has a place for actions at the bottom`() {
        compose.setContent {
            PullRequestDetailScreen(webhooks, detailOf(webhooks), failed = false, onBack = {}) {
                androidx.compose.material3.Text("Merge")
            }
        }

        compose.onNodeWithText("Merge").assertIsDisplayed()
    }

    @Test
    fun `the back arrow goes back`() {
        var backs = 0
        compose.setContent { PullRequestDetailScreen(webhooks, null, failed = false, onBack = { backs++ }) }

        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals(1, backs)
    }
}
