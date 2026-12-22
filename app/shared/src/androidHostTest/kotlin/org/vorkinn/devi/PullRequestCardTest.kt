package org.vorkinn.devi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheckState
import org.vorkinn.devi.github.PullRequestMergeableState
import org.vorkinn.devi.github.PullRequestState

private val GREEN = Color(0xFF2DA44E)
private val AMBER = Color(0xFFD4A72C)
private val RED = Color(0xFFCF222E)
private val GREY = Color(0xFF8C959F)

// Native graphics measure and draw for real, which the line count and dot colours depend on.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class PullRequestCardTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `shows the repository and number`() {
        show(pullRequest(7, "Add webhooks"))

        compose.onNodeWithText("nvor-labs/devi #7").assertIsDisplayed()
    }

    @Test
    fun `cuts a long title off after two lines`() {
        val title = "Add webhooks ".repeat(30)
        show(pullRequest(1, title))

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(title, useUnmergedTree = true).performSemanticsAction(
            SemanticsActions.GetTextLayoutResult
        ) {
            it(layouts)
        }

        assertEquals(2, layouts.single().lineCount)
    }

    @Test
    fun `shows a green dot when the checks succeeded`() = assertDot(PullRequestCheckState.SUCCESS, "passed", GREEN)

    @Test fun `shows an amber dot while the checks run`() = assertDot(PullRequestCheckState.PENDING, "pending", AMBER)

    @Test
    fun `shows an amber dot while checks are expected`() = assertDot(PullRequestCheckState.EXPECTED, "pending", AMBER)

    @Test fun `shows a red dot when the checks failed`() = assertDot(PullRequestCheckState.FAILURE, "failed", RED)

    @Test fun `shows a red dot when the checks errored`() = assertDot(PullRequestCheckState.ERROR, "failed", RED)

    @Test
    fun `shows a grey dot without checks`() {
        show(pullRequest(1, "Add webhooks").copy(statusCheckRollupState = null))

        assertDot("No checks", GREY)
    }

    @Test
    fun `marks only drafts as draft`() {
        show(
            pullRequest(1, "Add webhooks").copy(state = PullRequestState.DRAFT),
            pullRequest(2, "Fix deploy").copy(state = PullRequestState.OPEN),
        )

        compose.onNodeWithText("Add webhooks").assert(hasText("Draft"))
        compose.onNodeWithText("Fix deploy").assert(!hasText("Draft"))
    }

    @Test
    fun `marks only conflicting pull requests as conflicting`() {
        show(
            pullRequest(1, "Add webhooks").copy(mergeableState = PullRequestMergeableState.CONFLICTING),
            pullRequest(2, "Fix deploy").copy(mergeableState = PullRequestMergeableState.MERGEABLE),
            pullRequest(3, "Bump Ktor").copy(mergeableState = PullRequestMergeableState.UNKNOWN),
        )

        compose.onNodeWithText("Add webhooks").assert(hasText("Conflict"))
        compose.onNodeWithText("Fix deploy").assert(!hasText("Conflict"))
        compose.onNodeWithText("Bump Ktor").assert(!hasText("Conflict"))
    }

    @Test
    fun `marks only pull requests with auto-merge on`() {
        show(
            pullRequest(1, "Add webhooks").copy(autoMergeRequestEnabledAt = Instant.parse("2026-01-02T03:04:05Z")),
            pullRequest(2, "Fix deploy").copy(autoMergeRequestEnabledAt = null),
        )

        compose.onNodeWithText("Add webhooks").assert(hasText("Auto-merge"))
        compose.onNodeWithText("Fix deploy").assert(!hasText("Auto-merge"))
    }

    @Test
    fun `has a red edge on the left when it conflicts or its checks failed`() {
        show(
            pullRequest(1, "Add webhooks").copy(mergeableState = PullRequestMergeableState.CONFLICTING),
            pullRequest(2, "Fix deploy").copy(statusCheckRollupState = PullRequestCheckState.FAILURE),
            pullRequest(3, "Bump Ktor").copy(statusCheckRollupState = PullRequestCheckState.ERROR),
        )

        for (title in listOf("Add webhooks", "Fix deploy", "Bump Ktor")) assertEquals(RED, leftEdge(title), title)
    }

    @Test
    fun `has no red edge on the left while nothing is wrong with it`() {
        show(
            pullRequest(1, "Add webhooks").copy(statusCheckRollupState = PullRequestCheckState.SUCCESS),
            pullRequest(2, "Fix deploy").copy(statusCheckRollupState = PullRequestCheckState.PENDING),
            pullRequest(3, "Bump Ktor").copy(mergeableState = PullRequestMergeableState.UNKNOWN),
        )

        for (title in listOf("Add webhooks", "Fix deploy", "Bump Ktor")) assertNotEquals(RED, leftEdge(title), title)
    }

    @Test
    fun `reaches from one edge of the screen to the other`() {
        show(pullRequest(1, "Add webhooks"))

        val row = compose.onNodeWithText("Add webhooks").getBoundsInRoot()

        assertEquals(0.dp, row.left)
        assertEquals(compose.onRoot().getBoundsInRoot().right, row.right)
    }

    @Test
    fun `shows that it is loading until the first list arrives`() {
        compose.setContent { PullRequestList(null) }

        compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
        compose.onNodeWithText("No open pull requests").assertDoesNotExist()
    }

    @Test
    fun `says that there are no open pull requests`() {
        show()

        compose.onNodeWithText("No open pull requests").assertIsDisplayed()
        compose.onNodeWithText("Open pull requests across your repositories show up here.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Loading").assertDoesNotExist()
    }

    @Test
    fun `puts the most recently updated first`() {
        show(updated(1, "Middle", hours = 2), updated(2, "Oldest", hours = 1), updated(3, "Newest", hours = 3))

        val tops = listOf("Newest", "Middle", "Oldest").map { compose.onNodeWithText(it).getBoundsInRoot().top }

        assertTrue(tops[0] < tops[1] && tops[1] < tops[2], "Tops of newest, middle and oldest: $tops")
    }

    @Test
    fun `shows a newer pull request when at the top`() {
        var prs by mutableStateOf(numbered(1..30))
        compose.setContent { PullRequestList(prs) }
        val top = compose.onNodeWithText("Change 30").getBoundsInRoot().top

        prs = prs + updated(31, "Just updated", hours = 31)

        assertEquals(top, compose.onNodeWithText("Just updated").getBoundsInRoot().top)
    }

    @Test
    fun `stays on the same card when scrolled down and a newer one arrives`() {
        var prs by mutableStateOf(numbered(1..30))
        compose.setContent { PullRequestList(prs) }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
        val top = compose.onNodeWithText("Change 20").getBoundsInRoot().top

        prs = prs + updated(31, "Just updated", hours = 31)

        assertEquals(top, compose.onNodeWithText("Change 20").getBoundsInRoot().top)
    }

    private fun show(vararg prs: PullRequest) = compose.setContent { PullRequestList(prs.toList()) }

    private fun updated(number: Int, title: String, hours: Int) =
        pullRequest(number, title).copy(updatedAt = Instant.parse("2026-01-02T00:00:00Z") + hours.hours)

    private fun numbered(numbers: IntRange) = numbers.map { updated(it, "Change $it", hours = it) }

    private fun assertDot(state: PullRequestCheckState, checks: String, color: Color) {
        show(pullRequest(1, "Add webhooks").copy(statusCheckRollupState = state))

        assertDot("Checks $checks", color)
    }

    private fun assertDot(description: String, color: Color) {
        compose.onNodeWithText("Add webhooks").assert(hasContentDescription(description))

        val pixels = compose.onNodeWithContentDescription(description, useUnmergedTree = true).captureRedrawn()
        assertEquals(color, pixels[pixels.width / 2, pixels.height / 2])
    }

    /** The colour just inside the left edge of the pull request's row, halfway down it. */
    private fun leftEdge(title: String): Color {
        val pixels = compose.onNodeWithText(title).captureRedrawn()
        return pixels[1, pixels.height / 2]
    }
}
