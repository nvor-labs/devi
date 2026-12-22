package org.vorkinn.devi

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// Native graphics draw for real, which the colour depends on.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp-night")
@RunWith(RobolectricTestRunner::class)
class LoggingInScreenTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `says that it's logging in, in the middle of the screen`() {
        compose.setContent { LoggingInScreen() }

        val text = compose.onNodeWithText("Logging in…").assertIsDisplayed().getBoundsInRoot()
        val screen = compose.onRoot().getBoundsInRoot()
        assertEquals(screen.width.value / 2, (text.left.value + text.right.value) / 2, 1f)
        assertTrue(text.top > screen.height / 3 && text.bottom < screen.height * 2 / 3, "The text is at $text")
    }

    @Test
    fun `draws on the theme's canvas, as the app does once it's logged in`() {
        compose.setContent { LoggingInScreen() }

        val pixels = compose.onRoot().captureRedrawn()

        assertEquals(Color(0xFF0F1426), pixels[pixels.width / 2, pixels.height / 8])
    }
}
