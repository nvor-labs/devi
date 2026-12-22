package org.vorkinn.devi

import android.graphics.Bitmap
import android.graphics.Color
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import java.io.ByteArrayOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.ScreenshotResult

private const val PICTURE = "Screenshot of Kitchen"

@Config(qualifiers = "w400dp-h2000dp") // Tall enough for the whole page.
@GraphicsMode(GraphicsMode.Mode.NATIVE) // The pictures are really decoded.
@RunWith(RobolectricTestRunner::class)
class DeviceScreenshotTest {

    @get:Rule val compose = createComposeRule()
    @get:Rule val britishTime = BritishTime()
    @get:Rule val gallery = TestGallery()

    private val asked = mutableListOf<String>()
    private var answer = CompletableDeferred<ScreenshotResult>()
    private var device by mutableStateOf<Device?>(tablet())

    private fun show() {
        val clock = compose.mainClock.testClock()
        compose.setContent {
            DeviceDetailScreen(
                device,
                onBack = {},
                onScreenshot = {
                    asked += it
                    answer.await()
                },
                onCheckForUpdate = NO_UPDATE,
                clock = clock,
            )
        }
    }

    private fun button(): SemanticsNodeInteraction = compose.onNodeWithText("Take screenshot")

    private fun take(result: ScreenshotResult) {
        answer = CompletableDeferred(result)
        button().performClick()
        // The picture is decoded on another thread.
        compose.waitUntil { compose.onAllNodesWithText("Taking screenshot…").fetchSemanticsNodes().isEmpty() }
    }

    private fun picture() = compose.onNodeWithContentDescription(PICTURE)

    @Test
    fun `asks for this tablet's, and not again until there is an answer`() {
        show()
        button().performClick()

        assertEquals(listOf("a1b2c3d4e5f6"), asked)
        compose.onNodeWithText("Taking screenshot…").assertIsNotEnabled()

        answer.complete(ScreenshotResult.Refused("The tablet didn't answer"))
        button().assertIsEnabled()
    }

    @Test
    fun `shows the picture with when it was taken`() {
        show()
        compose.mainClock.advanceTimeBy(2.minutes.inWholeMilliseconds)

        take(ScreenshotResult.Taken(png()))

        picture().performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Taken 15:06").assertIsDisplayed()
    }

    @Test
    fun `opens the picture full screen and closes it again`() {
        show()
        take(ScreenshotResult.Taken(png()))

        picture().performClick()
        compose.onNode(hasContentDescription(PICTURE) and hasAnyAncestor(isDialog())).assertIsDisplayed()

        compose.onNodeWithContentDescription("Close").performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        picture().assertIsDisplayed()
    }

    @Test
    fun `says why there is none, without an old picture, and can try again`() {
        show()
        take(ScreenshotResult.Taken(png()))

        take(ScreenshotResult.Refused("The tablet didn't answer"))
        compose.onNodeWithText("The tablet didn't answer").assertIsDisplayed()
        picture().assertDoesNotExist()

        take(ScreenshotResult.Taken(png()))
        compose.onNodeWithText("The tablet didn't answer").assertDoesNotExist()
        picture().assertIsDisplayed()
    }

    @Test
    fun `says so when the picture can't be read`() {
        show()

        take(ScreenshotResult.Taken("not a picture".toByteArray()))

        compose.onNodeWithText("The picture couldn't be read").assertIsDisplayed()
        picture().assertDoesNotExist()
    }

    @Test
    fun `keeps the picture when the tablet reports again, and not for another tablet`() {
        show()
        take(ScreenshotResult.Taken(png()))

        device = tablet(age = 0.minutes)
        picture().assertIsDisplayed()

        device = tablet(name = "Hall", id = "0f1e2d3c4b5a")
        picture().assertDoesNotExist()
        compose.onNodeWithContentDescription("Screenshot of Hall").assertDoesNotExist()
    }

    private fun openPicture() {
        show()
        take(ScreenshotResult.Taken(png()))
        picture().performClick()
    }

    private fun save(until: String) {
        compose.onNodeWithText("Save").performClick()
        // The picture is written on another thread.
        compose.waitUntil { compose.onAllNodesWithText(until).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun `saves the picture to the phone's gallery as the tablet took it`() {
        val png = png()
        show()
        compose.mainClock.advanceTimeBy(5.seconds.inWholeMilliseconds)
        take(ScreenshotResult.Taken(png))
        picture().performClick()

        save(until = "Saved")

        val saved = gallery.pictures.single()
        assertContentEquals(png, saved.file.readBytes())
        assertEquals("Kitchen 2026-01-02 15.04.05.png", saved.values.getAsString(MediaStore.Images.Media.DISPLAY_NAME))
        assertEquals("image/png", saved.values.getAsString(MediaStore.Images.Media.MIME_TYPE))
        assertEquals("Pictures/Devi", saved.values.getAsString(MediaStore.Images.Media.RELATIVE_PATH))
    }

    @Test
    fun `saves a picture only once, and the next one too`() {
        openPicture()
        save(until = "Saved")
        compose.onNodeWithContentDescription("Close").performClick()

        picture().performClick()
        compose.onNodeWithText("Saved").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Close").performClick()

        take(ScreenshotResult.Taken(png()))
        picture().performClick()
        save(until = "Saved")
        assertEquals(2, gallery.pictures.size)
    }

    @Test
    fun `says so when the picture can't be saved, leaves nothing behind and can try again`() {
        openPicture()
        gallery.full = true

        save(until = "Couldn't save the picture")
        assertEquals(0, gallery.size)

        gallery.full = false
        save(until = "Saved")
        compose.onNodeWithText("Couldn't save the picture").assertDoesNotExist()
        assertEquals(1, gallery.pictures.size)
    }

    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
