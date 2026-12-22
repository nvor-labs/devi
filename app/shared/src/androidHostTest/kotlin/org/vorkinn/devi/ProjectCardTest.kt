package org.vorkinn.devi

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.ReleaseAction
import org.vorkinn.devi.releases.RunState

private val GREEN = Color(0xFF2DA44E)
private val AMBER = Color(0xFFD4A72C)
private val RED = Color(0xFFCF222E)
private val GREY = Color(0xFF8C959F)

// Native graphics draw for real, which the colours depend on.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp")
@RunWith(RobolectricTestRunner::class)
class ProjectCardTest {

    @get:Rule val compose = createComposeRule()

    private val opened = mutableListOf<String>()

    @Test
    fun `shows the project's latest version and the one in production`() {
        show(project("countdown-server", latest = version("v1.43.0", age = 2.hours), production = "v1.42.0"))

        compose.onNodeWithText("countdown-server").assertIsDisplayed()
        compose.onNodeWithText("Latest v1.43.0 · 2 h ago").assertIsDisplayed()
        compose.onNodeWithText("Production v1.42.0").assertIsDisplayed()
    }

    @Test
    fun `leaves out the versions it doesn't know and the buttons it doesn't have`() {
        show(project("devi"))

        compose.onNodeWithText("Latest", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Production", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Release").assertDoesNotExist()
        compose.onNodeWithText("Promote").assertDoesNotExist()
    }

    @Test
    fun `offers what can be started`() {
        show(project(release = ReleaseAction.Disabled("Nothing new"), promotion = promotion(version("v1.43.0"))))

        compose.onNodeWithText("Release").assertIsDisplayed()
        compose.onNodeWithText("Promote").assertIsDisplayed()
    }

    @Test
    fun `makes a run which waits for approval stand out, with when it started`() {
        show(RunState.WAITING_FOR_APPROVAL)

        run().assert(hasText("3 min ago"))
        assertEquals(AMBER, badgeColor("Waiting for approval"))
        assertDot("Needs a look", AMBER)
    }

    @Test
    fun `makes a run which failed stand out, with when it finished`() {
        show(RunState.FAILED)

        run().assert(hasText("2 min ago"))
        assertEquals(RED, badgeColor("Failed"))
        assertDot("Needs a look", RED)
    }

    @Test
    fun `shows a run which passed`() {
        show(RunState.PASSED)

        run().assert(hasText("Passed · 2 min ago"))
        assertDot("OK", GREEN)
    }

    @Test
    fun `shows a run which is under way`() {
        show(RunState.RUNNING)

        run().assert(hasText("Running · 3 min ago"))
        assertDot("Under way", AMBER)
    }

    @Test
    fun `shows a run which came to nothing`() {
        show(RunState.CANCELLED)

        run().assert(hasText("Cancelled · 2 min ago"))
        assertDot("Neither passed nor failed", GREY)
    }

    @Test
    fun `tapping a run whose jobs aren't known opens it on GitHub`() {
        show(RunState.WAITING_FOR_APPROVAL)

        run().assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(listOf("https://github.com/nvor-labs/countdown-server/actions/runs/7"), opened)
    }

    @Test
    fun `names a run by its workflow and its title, without saying the same twice`() {
        val names =
            mapOf(
                ("Promote" to "Promote v1.2.3") to "Promote v1.2.3",
                ("Release" to "v1.2.3") to "Release v1.2.3",
                ("Deploy" to "Deploy") to "Deploy",
                ("Deploy" to "") to "Deploy",
                ("Deploy" to "Add webhooks") to "Deploy: Add webhooks",
                ("Deploy" to "Deployment docs") to "Deploy: Deployment docs",
            )

        assertEquals(names.values.toList(), names.keys.map { (workflow, title) -> workflowRun(workflow, title).name })
    }

    private fun show(state: RunState) =
        show(project(runs = listOf(workflowRun("Promote", state = state, age = 3.minutes, id = 7))))

    private fun show(project: Project) {
        val browser =
            object : UriHandler {
                override fun openUri(uri: String) {
                    opened += uri
                }
            }
        compose.setContent {
            CompositionLocalProvider(LocalUriHandler provides browser) {
                ProjectCard(project, emptyMap(), START, noStarts())
            }
        }
    }

    private fun run() = compose.onNode(hasText("Promote v1.43.0") and hasClickAction())

    private fun assertDot(description: String, color: Color) {
        run().assert(hasContentDescription(description))

        val pixels = compose.onNodeWithContentDescription(description, useUnmergedTree = true).captureRedrawn()
        assertEquals(color, pixels[pixels.width / 2, pixels.height / 2])
    }

    /** The colour behind the badge's text, in the middle of its top edge. */
    private fun badgeColor(text: String): Color {
        val pixels = compose.onNodeWithText(text, useUnmergedTree = true).captureRedrawn()
        return pixels[pixels.width / 2, 1]
    }
}
