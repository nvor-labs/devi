package org.vorkinn.devi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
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

    private val opened = mutableListOf<String>()
    private val browser =
        object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }

    private fun show(pr: PullRequest? = webhooks, detail: PullRequestDetail? = detailOf(webhooks)) {
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides browser) {
                PullRequestDetailScreen(pr, detail, failed = false, onBack = {})
            }
        }
    }

    private fun showDescription(body: String) = show(detail = detailOf(webhooks, body = body))

    /** The description is parsed in the background, so it isn't there at once. */
    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 5_000)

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
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // Measures text as a phone does.
    @Config(qualifiers = "w360dp-h640dp")
    fun `shows all of a long repository's name and the number on a small screen`() {
        val long = webhooks.copy(repo = "nvor-labs/countdown-server", number = 1418)
        show(long, detailOf(long))

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("nvor-labs/countdown-server #1418", useUnmergedTree = true).performSemanticsAction(
            SemanticsActions.GetTextLayoutResult
        ) {
            it(layouts)
        }

        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().isLineEllipsized(0), "The title is cut off")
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
    fun `titles the checks and the description`() {
        show()

        compose.onNode(hasText("Checks") and isHeading()).performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Description") and isHeading()).performScrollTo().assertIsDisplayed()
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
    fun `a check spans the screen from edge to edge`() {
        show(detail = detailOf(webhooks, PullRequestCheck("server", PullRequestCheckStatus.SUCCESS, null)))

        val row = compose.onNodeWithText("server").performScrollTo().getBoundsInRoot()

        assertEquals(0.dp, row.left)
        assertEquals(compose.onRoot().getBoundsInRoot().right, row.right)
    }

    @Test
    fun `tapping a check opens its page`() {
        val check = PullRequestCheck("server", PullRequestCheckStatus.FAILURE, "https://ci.example.com/1")
        show(detail = detailOf(webhooks, check))

        compose.onNodeWithText("server").performScrollTo().performClick()

        assertEquals(listOf("https://ci.example.com/1"), opened)
    }

    @Test
    fun `a check without a page can't be tapped`() {
        show(detail = detailOf(webhooks, PullRequestCheck("server", PullRequestCheckStatus.SUCCESS, null)))

        compose.onNodeWithText("server").assertHasNoClickAction()
    }

    @Test
    fun `formats the description`() {
        showDescription("## Why\n\n**Because**")

        waitFor("Because")
        compose.onNodeWithText("Because").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("Why") and isHeading()).assertExists()
    }

    @Test
    fun `tapping a link in the description opens it`() {
        showDescription("See [the docs](https://example.com/docs)")

        waitFor("See the docs")
        compose.onNodeWithText("See the docs").performScrollTo().performFirstLinkClick()

        assertEquals(listOf("https://example.com/docs"), opened)
    }

    @Test
    fun `shows which items of a checklist are done`() {
        showDescription("- [x] Secret\n- [x] Policy\n- [ ] Deploy")

        waitFor("Deploy")
        compose.onAllNodes(hasStateDescription("Checked")).assertCountEquals(2)
        compose.onAllNodes(hasStateDescription("Unchecked")).assertCountEquals(1)
    }

    @Test
    fun `keeps the description's line breaks, as GitHub does`() {
        showDescription("**First**\nSecond")

        waitFor("First\nSecond")
    }

    @Test
    fun `shows an image in the description as a link to it`() {
        showDescription("Before ![the new tab](https://example.com/tab.png)")

        waitFor("Before the new tab")
        compose.onNodeWithText("Before the new tab").performScrollTo().performFirstLinkClick()

        assertEquals(listOf("https://example.com/tab.png"), opened)
    }

    @Test
    fun `an image which is a link goes where the link does`() {
        showDescription("[![build](https://example.com/badge.svg)](https://ci.example.com)")

        waitFor("build")
        compose.onNodeWithText("build").performScrollTo().performFirstLinkClick()

        assertEquals(listOf("https://ci.example.com"), opened)
    }

    @Test
    fun `shows the text of HTML in the description, without tags and comments`() {
        showDescription(
            """
            <!-- For
            the author -->
            <details>
            <summary>gradle/gradle (gradle)</summary>

            **Notes**

            </details>
            """
                .trimIndent()
        )

        waitFor("Notes")
        compose.onNodeWithText("gradle/gradle (gradle)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("the author", substring = true).assertDoesNotExist()
        compose.onNodeWithText("<", substring = true).assertDoesNotExist()
    }

    @Test
    fun `shows all of a long table cell`() {
        val long = "Restarts the container and waits for the host to report its new start time"
        showDescription("| Button | What it does |\n|---|---|\n| Restart | $long |")

        waitFor("Restart ")
        val cell = compose.onNodeWithText(long, substring = true)
        val layouts = mutableListOf<TextLayoutResult>()
        cell.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout -> getLayout(layouts) }

        assertFalse(layouts.single().hasVisualOverflow)
    }

    @Test
    fun `shows the new description when it changes`() {
        var body by mutableStateOf("**First**")
        compose.setContent {
            PullRequestDetailScreen(webhooks, detailOf(webhooks, body = body), failed = false, onBack = {})
        }
        waitFor("First")

        body = "**Second**"

        waitFor("Second")
        compose.onNodeWithText("First").assertDoesNotExist()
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
    fun `shows that it is loading in the middle of the screen's width, and no sections yet`() {
        show(detail = null)

        val spinner = compose.onNodeWithContentDescription("Loading").getBoundsInRoot()
        val screen = compose.onRoot().getBoundsInRoot()

        assertEquals((screen.left + screen.right).value / 2, (spinner.left + spinner.right).value / 2, 1f)
        compose.onNodeWithText("Add webhooks").assertIsDisplayed()
        compose.onNodeWithText("Checks").assertDoesNotExist()
        compose.onNodeWithText("Description").assertDoesNotExist()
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
    fun `has no place for actions until the pull request is known`() {
        compose.setContent {
            PullRequestDetailScreen(null, null, failed = false, onBack = {}) {
                androidx.compose.material3.Text("Merge")
            }
        }

        compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
        compose.onNodeWithText("Merge").assertDoesNotExist()
    }

    @Test
    fun `the back arrow goes back`() {
        var backs = 0
        compose.setContent { PullRequestDetailScreen(webhooks, null, failed = false, onBack = { backs++ }) }

        compose.onNodeWithContentDescription("Back").performClick()

        assertEquals(1, backs)
    }
}
