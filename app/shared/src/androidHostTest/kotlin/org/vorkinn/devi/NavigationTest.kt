package org.vorkinn.devi

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequestDetail

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class NavigationTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val webhooks = pullRequest(1, "Add webhooks")
    private val deploy = pullRequest(2, "Fix deploy")
    private val prs = MutableStateFlow(listOf(webhooks, deploy))

    private val detail: suspend (String) -> PullRequestDetail = { id ->
        detailOf(prs.value.single { it.id == id }, body = "The description of $id")
    }

    private fun waitFor(text: String) = compose.waitUntilAtLeastOneExists(hasText(text), 10_000)

    /** Runs [block] with [App] showing the list from a local server. */
    private fun withApp(
        merge: suspend (id: String, headRefOid: String) -> MergeResult = { _, _ -> MergeResult.Merged },
        block: () -> Unit,
    ) {
        withServer(prs, detail = detail, merge = merge) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client) }
            waitFor("Fix deploy")
            block()
        }
    }

    private fun openDeploy() {
        compose.onNodeWithText("Fix deploy").performClick()
        waitFor("The description of PR_2")
    }

    private val inDialog = hasAnyAncestor(isDialog())

    private fun confirmMerge() {
        compose.onNode(hasText("Merge") and hasClickAction() and !inDialog).performClick()
        compose.onNode(hasText("Merge") and hasClickAction() and inDialog).performClick()
    }

    @Test
    fun `merges from the detail screen the commit it shows`() {
        val asked = CopyOnWriteArrayList<Pair<String, String>>()
        val merge: suspend (String, String) -> MergeResult = { id, headRefOid ->
            asked += id to headRefOid
            MergeResult.Merged
        }

        withApp(merge) {
            openDeploy()

            confirmMerge()

            waitFor("Merged")
            assertEquals(listOf("PR_2" to deploy.headRefOid), asked.toList())
        }
    }

    @Test
    fun `a confirmed merge goes through even if the screen is left`() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Boolean>()
        val merge: suspend (String, String) -> MergeResult = { _, _ ->
            try {
                started.complete(Unit)
                release.await()
                finished.complete(true)
            } finally {
                finished.complete(false)
            }
            MergeResult.Merged
        }

        withApp(merge) {
            openDeploy()
            confirmMerge()
            compose.waitUntil(10_000) { started.isCompleted }

            compose.onNodeWithContentDescription("Back").performClick()
            waitFor("Add webhooks")

            // Long enough for a cancellation to reach the server, if one were sent.
            assertFailsWith<ComposeTimeoutException> { compose.waitUntil(2_000) { finished.isCompleted } }
            release.complete(Unit)
            compose.waitUntil(10_000) { finished.isCompleted }
            assertTrue(runBlocking { finished.await() })
        }
    }

    @Test
    fun `tapping a pull request shows its detail`() = withApp {
        openDeploy()

        compose.onNodeWithText("nvor-labs/devi #2").assertIsDisplayed()
        compose.onNodeWithText("Add webhooks").assertDoesNotExist()
    }

    @Test
    fun `the system back gesture returns to the list`() = withApp {
        openDeploy()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        waitFor("Add webhooks")
        compose.onNodeWithText("The description of PR_2").assertDoesNotExist()
    }

    @Test
    fun `the back arrow returns to the list`() = withApp {
        openDeploy()

        compose.onNodeWithContentDescription("Back").performClick()

        waitFor("Add webhooks")
        compose.onNodeWithText("The description of PR_2").assertDoesNotExist()
    }

    @Test
    fun `returns to the list once the open pull request leaves it`() = withApp {
        openDeploy()

        prs.value = listOf(webhooks)

        waitFor("Add webhooks")
        compose.onNodeWithText("The description of PR_2").assertDoesNotExist()
    }

    @Test
    fun `returns to the same place in the list`() {
        prs.value = (1..100).map { pullRequest(it, "Change $it") }

        withServer(prs, detail = detail) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client) }
            waitFor("Change 1")
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(80)
            compose.onNodeWithText("Change 81").performClick()
            waitFor("The description of PR_81")

            compose.onNodeWithContentDescription("Back").performClick()

            waitFor("Change 81")
            compose.onNodeWithText("Change 81").assertIsDisplayed()
        }
    }

    @Test
    fun `keeps a restored pull request open until the first list says it is gone`() {
        val listReady = MutableStateFlow(true)
        val served = flow {
            listReady.first { it }
            emitAll(prs)
        }
        val restoration = StateRestorationTester(compose)

        withServer(served, detail = { detailOf(deploy, body = "The description of $it") }) { url ->
            val client = DeviClient({ TOKEN }, url)
            restoration.setContent { App(client) }
            waitFor("Fix deploy")
            openDeploy()

            listReady.value = false
            restoration.emulateSavedInstanceStateRestore()

            waitFor("The description of PR_2")

            prs.value = listOf(webhooks)
            listReady.value = true

            waitFor("Add webhooks")
            compose.onNodeWithText("The description of PR_2").assertDoesNotExist()
        }
    }
}
