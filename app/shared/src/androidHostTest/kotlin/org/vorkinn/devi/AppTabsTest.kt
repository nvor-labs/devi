package org.vorkinn.devi

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@GraphicsMode(GraphicsMode.Mode.NATIVE) // Measures text as a phone does.
@RunWith(RobolectricTestRunner::class)
class AppTabsTest {

    @get:Rule val compose = createComposeRule()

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
