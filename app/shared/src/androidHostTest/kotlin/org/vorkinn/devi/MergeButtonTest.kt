package org.vorkinn.devi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vorkinn.devi.github.MergeAction
import org.vorkinn.devi.github.MergeResult

private const val HEAD = "0123456789abcdef0123456789abcdef01234567"

@RunWith(RobolectricTestRunner::class)
class MergeButtonTest {

    @get:Rule val compose = createComposeRule()

    private val sent = mutableListOf<Pair<String, String>>()
    private val answer = CompletableDeferred<MergeResult>()

    private var pr by mutableStateOf(pullRequest(1, "Add webhooks"))

    private fun show(action: MergeAction = MergeAction.Merge) {
        pr = pr.copy(mergeAction = action)
        compose.setContent {
            MergeButton(
                pr,
                onMerge = { id, headRefOid ->
                    sent += id to headRefOid
                    answer.await()
                },
            )
        }
    }

    private fun button(label: String) = compose.onNode(hasText(label) and hasClickAction() and !inDialog)

    private fun dialogButton(label: String) = compose.onNode(hasText(label) and hasClickAction() and inDialog)

    private val inDialog = hasAnyAncestor(isDialog())

    @Test
    fun `offers to merge`() {
        show(MergeAction.Merge)

        button("Merge").assertIsEnabled()
    }

    @Test
    fun `offers to merge when green`() {
        show(MergeAction.MergeWhenGreen)

        button("Merge when green").assertIsEnabled()
    }

    @Test
    fun `says why it can't merge`() {
        show(MergeAction.Disabled("Checks are failing"))

        button("Merge").assertIsNotEnabled()
        compose.onNodeWithText("Checks are failing").assertIsDisplayed()
    }

    @Test
    fun `names the pull request and sends nothing until that's confirmed`() {
        show()

        button("Merge").performClick()

        compose.onNode(hasText("nvor-labs/devi #1", substring = true) and inDialog).assertIsDisplayed()
        compose.onNode(hasText("Add webhooks", substring = true) and inDialog).assertIsDisplayed()
        assertEquals(emptyList(), sent)

        dialogButton("Merge").performClick()
        compose.waitForIdle()

        assertEquals(listOf("PR_1" to HEAD), sent)
    }

    @Test
    fun `cancelling sends nothing`() {
        show()

        button("Merge").performClick()
        dialogButton("Cancel").performClick()

        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `merges the commit that was there when the user was asked`() {
        show()
        button("Merge").performClick()

        pr = pr.copy(headRefOid = "f".repeat(40), title = "Something else")
        compose.waitForIdle()
        compose.onNode(hasText("Add webhooks", substring = true) and inDialog).assertIsDisplayed()
        dialogButton("Merge").performClick()
        compose.waitForIdle()

        assertEquals(listOf("PR_1" to HEAD), sent)
    }

    @Test
    fun `warns that auto-merge takes later commits too`() {
        show(MergeAction.MergeWhenGreen)

        button("Merge when green").performClick()

        compose
            .onNode(hasText("including commits pushed after this", substring = true) and inDialog)
            .assertIsDisplayed()
    }

    @Test
    fun `can't be asked twice while GitHub is being asked`() {
        show()

        confirmMerge()

        button("Merging…").assertIsNotEnabled()
    }

    @Test
    fun `stays off once merged`() {
        show()
        confirmMerge()

        answer.complete(MergeResult.Merged)

        button("Merged").assertIsNotEnabled()
    }

    @Test
    fun `stays off once auto-merge is on`() {
        show(MergeAction.MergeWhenGreen)
        button("Merge when green").performClick()
        dialogButton("Merge when green").performClick()

        answer.complete(MergeResult.AutoMergeEnabled)

        button("Merges when green").assertIsNotEnabled()
    }

    @Test
    fun `shows why it was refused and can be tried again`() {
        show()
        confirmMerge()

        answer.complete(MergeResult.Refused("Head branch was modified"))

        compose.onNodeWithText("Head branch was modified").assertIsDisplayed()
        button("Merge").assertIsEnabled()
    }

    @Test
    fun `forgets the refusal when shown another pull request`() {
        show()
        confirmMerge()
        answer.complete(MergeResult.Refused("Head branch was modified"))
        compose.waitForIdle()

        pr = pullRequest(2, "Fix deploy")

        compose.onNodeWithText("Head branch was modified").assertDoesNotExist()
    }

    private fun confirmMerge() {
        button("Merge").performClick()
        dialogButton("Merge").performClick()
        compose.waitForIdle()
    }
}
