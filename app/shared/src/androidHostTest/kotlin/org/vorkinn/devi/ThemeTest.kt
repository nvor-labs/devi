package org.vorkinn.devi

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val MIDNIGHT_NAVY = Color(0xFF0F1426)
private val COOL_SLATE = Color(0xFFF5F7FB)

/** The least contrast at which WCAG counts small text as legible. */
private const val LEGIBLE_CONTRAST = 4.5f

@RunWith(RobolectricTestRunner::class)
class ThemeTest {

    @get:Rule val compose = createComposeRule()

    @Test
    fun `draws on midnight navy when dark and on cool slate when light`() {
        val (dark, light) = schemes()

        assertEquals(MIDNIGHT_NAVY, dark.background)
        assertEquals(MIDNIGHT_NAVY, dark.surface)
        assertEquals(COOL_SLATE, light.background)
        assertEquals(COOL_SLATE, light.surface)
        assertTrue(dark.surface.luminance() < light.surface.luminance())
    }

    @Test
    fun `the light canvas isn't pure white`() {
        val (_, light) = schemes()

        assertNotEquals(Color.White, light.background)
    }

    @Test
    fun `the bars and the section bands stand out from the canvas`() {
        schemes().toList().forEach { scheme ->
            assertNotEquals(scheme.surface, scheme.surfaceContainer)
            assertNotEquals(scheme.surface, scheme.surfaceContainerLow)
            assertNotEquals(scheme.surfaceContainer, scheme.outlineVariant)
        }
    }

    @Test
    fun `errors are red in both`() {
        schemes().toList().forEach { scheme ->
            val color = scheme.error
            assertTrue(color.red > 0.6f && color.green < 0.3f && color.blue < 0.3f, "The colour is $color")
        }
    }

    @Test
    fun `what is written in red is legible wherever it is written`() {
        schemes().toList().forEach { scheme ->
            // The canvas, a row which needs a look, and the bars, which the dialogs have the colour of.
            val flaggedRow = BAD_COLOR.copy(alpha = WASH_ALPHA).compositeOver(scheme.surface)
            listOf(scheme.surface, flaggedRow, scheme.surfaceContainer).forEach { behind ->
                val contrast = contrast(scheme.error, behind)
                assertTrue(contrast >= LEGIBLE_CONTRAST, "A contrast of $contrast for ${scheme.error} on $behind")
            }
        }
    }

    @Test
    @Config(qualifiers = "night")
    fun `is dark when the phone is`() {
        assertEquals(MIDNIGHT_NAVY, systemScheme().background)
    }

    @Test
    @Config(qualifiers = "notnight")
    fun `is light when the phone is`() {
        assertEquals(COOL_SLATE, systemScheme().background)
    }

    @Test
    fun `titles are semi-bold and numbers in labels line up`() {
        lateinit var typography: Typography
        compose.setContent { DeviTheme { typography = MaterialTheme.typography } }
        compose.waitForIdle()

        assertEquals(20.sp, typography.titleLarge.fontSize)
        assertEquals(15.sp, typography.titleMedium.fontSize)
        listOf(typography.titleLarge, typography.titleMedium, typography.titleSmall).forEach {
            assertEquals(FontWeight.SemiBold, it.fontWeight)
        }
        listOf(typography.labelMedium, typography.labelSmall).forEach {
            assertEquals("tnum", it.fontFeatureSettings)
        }
    }

    // Native graphics draw for real, which the colour depends on.
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h640dp-night")
    fun `the app draws on the theme's canvas`() {
        // Nothing listens there, so the tab stays as it is before the first list.
        val client = DeviClient({ TOKEN }, serverUrl(freePort()))
        compose.setContent { App(client) }

        val pixels = compose.onRoot().captureRedrawn()

        // Between the spinner in the middle and the bar at the bottom.
        assertEquals(MIDNIGHT_NAVY, pixels[pixels.width / 2, pixels.height * 3 / 4])
    }

    /** How far apart two colours are in brightness, as WCAG counts it: from 1 to 21. */
    private fun contrast(a: Color, b: Color): Float {
        val (lighter, darker) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun schemes(): Pair<ColorScheme, ColorScheme> {
        lateinit var dark: ColorScheme
        lateinit var light: ColorScheme
        compose.setContent {
            DeviTheme(darkTheme = true) { dark = MaterialTheme.colorScheme }
            DeviTheme(darkTheme = false) { light = MaterialTheme.colorScheme }
        }
        compose.waitForIdle()
        return dark to light
    }

    private fun systemScheme(): ColorScheme {
        lateinit var scheme: ColorScheme
        compose.setContent { DeviTheme { scheme = MaterialTheme.colorScheme } }
        compose.waitForIdle()
        return scheme
    }
}
