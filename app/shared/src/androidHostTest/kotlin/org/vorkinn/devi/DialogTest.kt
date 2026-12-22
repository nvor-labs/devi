package org.vorkinn.devi

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vorkinn.devi.github.MergeResult

/** What a dialog warns of is written in red, which is legible on the bars' colour and not on Material's own. */
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Draws for real, which the colours depend on.
@Config(qualifiers = "w360dp-h640dp")
@RunWith(RobolectricTestRunner::class)
class DialogTest {

    @get:Rule val compose = createComposeRule()

    private lateinit var colors: ColorScheme

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            DeviTheme(darkTheme = true) {
                colors = MaterialTheme.colorScheme
                content()
            }
        }
    }

    @Test
    fun `asks which version to start on the bars' colour`() {
        show {
            StartDialog(
                "Promote",
                options = listOf(VersionOption("v1.43.0", "2 h ago")),
                preselected = "v1.43.0",
                onConfirm = {},
                onDismiss = {},
            ) {
                Text("nvor-labs/countdown-server")
            }
        }

        assertEquals(colors.surfaceContainer, dialogColor())
    }

    @Test
    fun `asks whether to merge on the bars' colour`() {
        show { MergeButton(pullRequest(1, "Add webhooks"), onMerge = { _, _ -> MergeResult.Merged }) }
        compose.onNodeWithText("Merge").performClick()

        assertEquals(colors.surfaceContainer, dialogColor())
    }

    @Test
    fun `asks whether to restart on the bars' colour`() {
        show { RestartButton(container("caddy"), enabled = true, onRestart = {}) }
        compose.onNodeWithContentDescription("Restart caddy").performClick()

        assertEquals(colors.surfaceContainer, dialogColor())
    }

    /** The colour of the dialog, between its top edge and its title. */
    private fun dialogColor(): Color {
        val pixels = compose.onNode(isDialog()).captureRedrawn()
        return pixels[pixels.width / 2, 8]
    }
}
