package org.vorkinn.devi

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.vorkinn.devi.releases.ReleaseAction
import org.vorkinn.devi.releases.RunState
import org.vorkinn.devi.releases.StartResult

@Config(qualifiers = "w400dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class ReleaseButtonTest {

    @get:Rule val compose = createComposeRule()

    private val sent = mutableListOf<Triple<String, String, String>>()
    private val answer = CompletableDeferred<StartResult>()

    private var project by mutableStateOf(project(release = AVAILABLE, runs = listOf(workflowRun(id = 1))))
    private var showing by mutableStateOf(true)

    private fun show(action: ReleaseAction = AVAILABLE) {
        project = project.copy(release = action)
        compose.setContent {
            val scope = rememberCoroutineScope()
            val starts = remember {
                Starts(
                    scope,
                    release = { repo, tag, commit ->
                        sent += Triple(repo, tag, commit)
                        answer.await()
                    },
                    promote = { _, _ -> error("Not a promotion") },
                )
            }
            val release = project.release
            if (showing && release != null) ReleaseButton(project, release, starts)
        }
    }

    private val inDialog = hasAnyAncestor(isDialog())

    private fun button(label: String) = compose.onNode(hasText(label) and hasClickAction() and !inDialog)

    private fun dialogButton(label: String) =
        compose.onNode(hasText(label) and hasClickAction() and !isSelectable() and inDialog)

    private fun option(tag: String) = compose.onNode(hasText(tag) and isSelectable() and inDialog)

    @Test
    fun `says why it can't release`() {
        show(ReleaseAction.Disabled("Nothing new since v1.43.0"))

        button("Release").assertIsNotEnabled()
        compose.onNodeWithText("Nothing new since v1.43.0").assertIsDisplayed()
    }

    @Test
    fun `offers each next version, with the minor one picked`() {
        show()

        button("Release").performClick()

        option("v1.43.1").assertIsNotSelected()
        option("v1.44.0").assertIsSelected()
        option("v2.0.0").assertIsNotSelected()
    }

    @Test
    fun `names the repository and the commit, and sends nothing until that's confirmed`() {
        show()

        button("Release").performClick()

        compose.onNode(hasText("nvor-labs/countdown-server") and inDialog).assertIsDisplayed()
        compose.onNode(hasText("Add webhooks (0123456)") and inDialog).assertIsDisplayed()
        assertEquals(emptyList(), sent)

        dialogButton("Release v1.44.0").performClick()
        compose.waitForIdle()

        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(listOf(Triple("nvor-labs/countdown-server", "v1.44.0", COMMIT)), sent)
    }

    @Test
    fun `releases the version that was picked`() {
        show()

        button("Release").performClick()
        option("v1.43.1").performClick()
        option("v1.43.1").assertIsSelected()
        option("v1.44.0").assertIsNotSelected()
        dialogButton("Release v1.43.1").performClick()
        compose.waitForIdle()

        assertEquals(listOf(Triple("nvor-labs/countdown-server", "v1.43.1", COMMIT)), sent)
    }

    @Test
    fun `cancelling sends nothing`() {
        show()

        button("Release").performClick()
        dialogButton("Cancel").performClick()

        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `releases the commit that was there when the user was asked`() {
        show()
        button("Release").performClick()

        project = project.copy(release = AVAILABLE.copy(commit = "f".repeat(40), commitTitle = "Something else"))
        compose.waitForIdle()
        compose.onNode(hasText("Add webhooks (0123456)") and inDialog).assertIsDisplayed()
        dialogButton("Release v1.44.0").performClick()
        compose.waitForIdle()

        assertEquals(listOf(Triple("nvor-labs/countdown-server", "v1.44.0", COMMIT)), sent)
    }

    @Test
    fun `can't be asked twice while GitHub is being asked, even if the button was away`() {
        show()

        confirmRelease()
        button("Starting…").assertIsNotEnabled()

        // As when its card scrolls away.
        showing = false
        compose.waitForIdle()
        showing = true

        button("Starting…").assertIsNotEnabled()
    }

    @Test
    fun `shows why it was refused and can be tried again`() {
        show()
        confirmRelease()

        answer.complete(StartResult.Refused("There is a newer commit"))

        compose.onNodeWithText("There is a newer commit").assertIsDisplayed()
        button("Release").assertIsEnabled()
    }

    @Test
    fun `says that it has started until its run shows, and can be used again`() {
        show()
        confirmRelease()

        answer.complete(StartResult.Started)

        compose.onNodeWithText("Started releasing v1.44.0").assertIsDisplayed()
        button("Release").assertIsEnabled()

        val before = workflowRun(id = 1, state = RunState.CANCELLED)
        project = project.copy(runs = listOf(before))
        compose.onNodeWithText("Started releasing v1.44.0").assertIsDisplayed()

        project = project.copy(runs = listOf(workflowRun(id = 2, state = RunState.QUEUED), before))
        compose.onNodeWithText("Started releasing v1.44.0").assertDoesNotExist()
    }

    private fun confirmRelease() {
        button("Release").performClick()
        dialogButton("Release v1.44.0").performClick()
        compose.waitForIdle()
    }
}
