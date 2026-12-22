package org.vorkinn.devi

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class AppTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `shows the title of every pull request`() {
        compose.setContent {
            PullRequestList(listOf(pullRequest(1, "Add webhooks"), pullRequest(2, "Fix deploy")))
        }

        compose.onNodeWithText("Add webhooks").assertIsDisplayed()
        compose.onNodeWithText("Fix deploy").assertIsDisplayed()
    }

    @Test
    fun `shows the server's pull requests and follows updates`() {
        val prs = MutableStateFlow(listOf(pullRequest(1, "Add webhooks")))

        withServer(prs) { url ->
            val client = DeviClient(TOKEN, url)
            compose.setContent { App(client) }
            compose.waitUntilAtLeastOneExists(hasText("Add webhooks"), 10_000)

            prs.value = listOf(pullRequest(2, "Fix deploy"))

            compose.waitUntilAtLeastOneExists(hasText("Fix deploy"), 10_000)
            compose.onNodeWithText("Add webhooks").assertDoesNotExist()
        }
    }
}
