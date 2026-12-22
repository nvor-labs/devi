package org.vorkinn.devi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class AppTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `shows the title of every pull request`() {
        compose.setContent {
            PullRequestList(listOf(pullRequest(1, "Add webhooks"), pullRequest(2, "Fix deploy")))
        }

        compose.onNodeWithText("Add webhooks").assertIsDisplayed()
        compose.onNodeWithText("Fix deploy").assertIsDisplayed()
    }

    @Test
    fun `tapping a pull request opens it by id`() {
        val opened = mutableListOf<String>()
        compose.setContent {
            PullRequestList(
                listOf(pullRequest(1, "Add webhooks"), pullRequest(2, "Fix deploy")),
                onOpen = { opened += it },
            )
        }

        compose.onNodeWithText("Fix deploy").performClick()

        assertEquals(listOf("PR_2"), opened)
    }

    @Test
    fun `shows the server's pull requests and follows updates`() {
        val prs = MutableStateFlow(listOf(pullRequest(1, "Add webhooks")))

        withServer(prs) { url ->
            val client = DeviClient({ TOKEN }, url)
            compose.setContent { App(client) }
            compose.waitUntilAtLeastOneExists(hasText("Add webhooks"), 10_000)

            prs.value = listOf(pullRequest(2, "Fix deploy"))

            compose.waitUntilAtLeastOneExists(hasText("Fix deploy"), 10_000)
            compose.onNodeWithText("Add webhooks").assertDoesNotExist()
        }
    }

    @Test
    fun `keeps the last pull requests while reconnecting`() {
        val port = freePort()
        val client = DeviClient({ TOKEN }, serverUrl(port), firstRetryDelay = 50.milliseconds)

        withServer(MutableStateFlow(listOf(pullRequest(1, "Add webhooks"))), port) {
            compose.setContent { App(client) }
            compose.waitUntilAtLeastOneExists(hasText("Add webhooks"), 10_000)
        }

        compose.waitForIdle()
        compose.onNodeWithText("Add webhooks").assertIsDisplayed()

        withServer(MutableStateFlow(listOf(pullRequest(2, "Fix deploy"))), port) {
            compose.waitUntilAtLeastOneExists(hasText("Fix deploy"), 15_000)
            compose.onNodeWithText("Add webhooks").assertDoesNotExist()
        }
    }

    @Test
    fun `connects again after coming back from the background`() {
        var tokensAsked = 0
        val subscribers = MutableStateFlow(0)
        val prs = MutableStateFlow(listOf(pullRequest(1, "Add webhooks")))
        val served = prs.onStart { subscribers.update { it + 1 } }.onCompletion { subscribers.update { it - 1 } }
        val owner =
            object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry.createUnsafe(this)
            }

        withServer(served) { url ->
            val client = DeviClient({ TOKEN.also { tokensAsked++ } }, url)
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            compose.setContent {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) { App(client) }
            }
            compose.waitUntilAtLeastOneExists(hasText("Add webhooks"), 10_000)

            compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.CREATED }
            compose.waitUntil(10_000) { subscribers.value == 0 }
            prs.value = listOf(pullRequest(2, "Fix deploy"))
            compose.onNodeWithText("Add webhooks").assertIsDisplayed()

            compose.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }

            compose.waitUntilAtLeastOneExists(hasText("Fix deploy"), 10_000)
            assertEquals(2, tokensAsked)
        }
    }
}
