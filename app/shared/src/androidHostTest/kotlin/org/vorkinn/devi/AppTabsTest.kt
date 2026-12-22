package org.vorkinn.devi

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE) // Measures text and draws colours as a phone does.
@RunWith(RobolectricTestRunner::class)
class AppTabsTest {

    @get:Rule val compose = createComposeRule()

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `both bars have their own colour, apart from the canvas between them`() {
        lateinit var colors: ColorScheme
        compose.setContent {
            DeviTheme(darkTheme = true) {
                colors = MaterialTheme.colorScheme
                AppTabs(AppTab.PULL_REQUESTS, onSelect = {}, onAlertsOpen = {}) {}
            }
        }

        val pixels = compose.onRoot().captureRedrawn()

        assertNotEquals(colors.background, colors.surfaceContainer)
        assertEquals(colors.surfaceContainer, pixels[2, 2])
        assertEquals(colors.surfaceContainer, pixels[2, pixels.height - 2])
        assertEquals(colors.background, pixels[pixels.width / 2, pixels.height / 2])
    }

    @Test
    fun `is called Devi on every tab, and the bell opens the alerts`() {
        var opened = 0
        var selected by mutableStateOf(AppTab.PULL_REQUESTS)
        compose.setContent { AppTabs(selected, onSelect = { selected = it }, onAlertsOpen = { opened++ }) {} }

        AppTab.entries.forEach { tab ->
            compose.onNodeWithText(tab.label).performClick()
            compose.onNodeWithText("Devi").assertIsDisplayed()
        }
        compose.onNodeWithContentDescription("Alerts").performClick()

        assertEquals(1, opened)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `every label fits on one line of a small screen with large text`() {
        RuntimeEnvironment.setFontScale(1.3f)
        compose.setContent { AppTabs(AppTab.PULL_REQUESTS, onSelect = {}, onAlertsOpen = {}) {} }

        AppTab.entries.forEach { tab ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(tab.label, useUnmergedTree = true).performSemanticsAction(
                SemanticsActions.GetTextLayoutResult
            ) {
                it(layouts)
            }
            assertEquals(1, layouts.single().lineCount, tab.label)
            assertFalse(layouts.single().hasVisualOverflow, tab.label)
        }
    }
}
