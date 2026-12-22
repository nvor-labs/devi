package org.vorkinn.devi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val RED = Color(0xFFCF222E)

// Native graphics draw for real, which the colours depend on.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
@RunWith(RobolectricTestRunner::class)
class ListPartsTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `a row which needs a look has a red edge on the left, and no other row has`() {
        compose.setContent {
            Column {
                Box(Modifier.testTag("flagged").fillMaxWidth().height(48.dp).attentionRow(flagged = true))
                Box(Modifier.testTag("plain").fillMaxWidth().height(48.dp).attentionRow(flagged = false))
            }
        }

        val flagged = compose.onNodeWithTag("flagged").captureRedrawn()
        assertEquals(RED, flagged[1, flagged.height / 2])
        // Only a wash of it under the rest of the row, which stays legible.
        assertNotEquals(RED, flagged[flagged.width / 2, flagged.height / 2])
        val plain = compose.onNodeWithTag("plain").captureRedrawn()
        assertNotEquals(RED, plain[1, plain.height / 2])
    }

    @Test
    fun `a badge is a chip, and the one which matters most has the accent's colour`() {
        lateinit var colors: ColorScheme
        compose.setContent {
            DeviTheme(darkTheme = true) {
                colors = MaterialTheme.colorScheme
                Surface {
                    Row {
                        Badge("Latest v1.43.0")
                        Badge("Production v1.42.0", accent = true)
                    }
                }
            }
        }

        assertNotEquals(colors.surface, colors.surfaceContainerHigh)
        assertEquals(colors.surfaceContainerHigh, badgeColor("Latest v1.43.0"))
        assertEquals(colors.primaryContainer, badgeColor("Production v1.42.0"))
    }

    @Test
    fun `a section's title is a heading on a band from edge to edge`() {
        compose.setContent { SectionTitle("Servers") }

        val band = compose.onNodeWithText("Servers").assert(isHeading()).getBoundsInRoot()

        assertEquals(0.dp, band.left)
        assertEquals(compose.onRoot().getBoundsInRoot().right, band.right)
    }

    @Test
    fun `says in the middle of the screen's width that there is nothing to list`() {
        compose.setContent {
            EmptyNote("No hosts here yet", "Servers and Pis show up here once they join the tailnet.")
        }

        assertEquals(screenCentre().first, compose.onNodeWithText("No hosts here yet").centre().first, 1f)
    }

    @Test
    fun `spins in the middle of the screen until a list arrives`() {
        compose.setContent { CenteredLoading() }

        val spinner = compose.onNodeWithContentDescription("Loading").centre()

        assertEquals(screenCentre().first, spinner.first, 1f)
        assertEquals(screenCentre().second, spinner.second, 1f)
    }

    @Test
    fun `the top bar has the bars' colour rather than the canvas's`() {
        lateinit var colors: ColorScheme
        compose.setContent {
            DeviTheme(darkTheme = true) {
                colors = MaterialTheme.colorScheme
                Scaffold(topBar = { DeviTopAppBar(title = { Text("Alerts") }) }) {}
            }
        }

        val pixels = compose.onRoot().captureRedrawn()

        assertNotEquals(colors.background, colors.surfaceContainer)
        assertEquals(colors.surfaceContainer, pixels[pixels.width - 2, 2])
        assertEquals(colors.background, pixels[pixels.width / 2, pixels.height / 2])
    }

    /** The colour behind the badge's text, in the middle of its top edge. */
    private fun badgeColor(text: String): Color {
        val pixels = compose.onNodeWithText(text, useUnmergedTree = true).captureRedrawn()
        return pixels[pixels.width / 2, 1]
    }

    private fun screenCentre() = compose.onRoot().centre()

    /** Where the middle of the node is, in dp from the left and from the top. */
    private fun SemanticsNodeInteraction.centre(): Pair<Float, Float> {
        val bounds = getBoundsInRoot()
        return (bounds.left.value + bounds.right.value) / 2 to (bounds.top.value + bounds.bottom.value) / 2
    }
}
