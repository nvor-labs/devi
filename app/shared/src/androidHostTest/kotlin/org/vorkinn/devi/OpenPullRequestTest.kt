package org.vorkinn.devi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequestCheck
import org.vorkinn.devi.github.PullRequestCheckStatus
import org.vorkinn.devi.github.PullRequestDetail

@RunWith(RobolectricTestRunner::class)
class OpenPullRequestTest {

    @get:Rule val compose = createComposeRule()

    private val webhooks = pullRequest(1, "Add webhooks")
    private val running = detailOf(webhooks, PullRequestCheck("server", PullRequestCheckStatus.PENDING, null))
    private val passed = detailOf(webhooks, PullRequestCheck("server", PullRequestCheckStatus.SUCCESS, null))

    private val asked = mutableListOf<String>()
    private var answer: () -> PullRequestDetail = { passed }
    private var listEntry by mutableStateOf(webhooks)

    private val owner =
        object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this)
        }

    private fun open() {
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                OpenPullRequest(
                    "PR_1",
                    listEntry,
                    fetch = {
                        asked += it
                        answer()
                    },
                    onMerge = { _, _ -> MergeResult.Merged },
                    onBack = {},
                )
            }
        }
        compose.waitForIdle()
    }

    private fun pass(milliseconds: Long) {
        compose.mainClock.advanceTimeBy(milliseconds)
        compose.waitForIdle()
    }

    @Test
    fun `fetches the pull request when it opens`() {
        open()

        assertEquals(listOf("PR_1"), asked)
        compose.onNodeWithText("+12 −3, 4 files").assertIsDisplayed()
    }

    @Test
    fun `the merge button is as far from the screen's edges as what is above it`() {
        open()

        val button = compose.onNode(hasClickAction() and hasText("Merge")).getBoundsInRoot()

        assertEquals(16.dp, button.left)
        assertEquals(compose.onRoot().getBoundsInRoot().right - 16.dp, button.right)
    }

    @Test
    fun `fetches again when its entry in the list changes`() {
        open()
        answer = { detailOf(webhooks.copy(title = "Renamed")) }

        listEntry = webhooks.copy(title = "Renamed")
        compose.waitForIdle()

        assertEquals(2, asked.size)
        compose.onNodeWithText("Renamed").assertIsDisplayed()

        listEntry = webhooks.copy(title = "Renamed")
        compose.waitForIdle()

        assertEquals(2, asked.size)
    }

    @Test
    fun `fetches every 10 seconds while a check is running, and stops once none is`() {
        answer = { running }
        open()

        pass(milliseconds = 9_000)
        assertEquals(1, asked.size)
        pass(milliseconds = 1_100)
        assertEquals(2, asked.size)

        answer = { passed }
        pass(milliseconds = 10_100)
        assertEquals(3, asked.size)

        pass(milliseconds = 60_000)
        assertEquals(3, asked.size)
    }

    @Test
    fun `doesn't poll in the background, and fetches again on coming back`() {
        answer = { running }
        open()

        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
        pass(milliseconds = 60_000)
        assertEquals(1, asked.size)

        compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        compose.waitForIdle()
        assertEquals(2, asked.size)
    }

    @Test
    fun `keeps what it has when a refresh fails, and goes on trying while a check was running`() {
        answer = { running }
        open()

        answer = { error("Offline") }
        pass(milliseconds = 10_100)
        compose.onNodeWithText("Couldn't refresh, so this may be out of date").assertIsDisplayed()
        compose.onNodeWithText("server").assertExists()

        answer = { passed }
        pass(milliseconds = 10_100)
        compose.onNodeWithText("Couldn't refresh, so this may be out of date").assertDoesNotExist()
        assertEquals(3, asked.size)
    }

    @Test
    fun `fetches again when asked to after failing`() {
        answer = { error("Offline") }
        open()
        compose.onNodeWithText("Couldn't load the pull request").assertIsDisplayed()

        answer = { passed }
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("+12 −3, 4 files").assertIsDisplayed()
        assertEquals(2, asked.size)
    }
}
