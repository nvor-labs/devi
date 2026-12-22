package org.vorkinn.devi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.test.assertEquals
import org.junit.Test

class ZoomTest {

    /** Of the screen, and of a picture which fills it. */
    private val size = IntSize(400, 800)

    /** By the distance, as an offset can also be a negative zero. */
    private fun assertWhole(zoom: Zoom) = assertEquals(1f to 0f, zoom.scale to zoom.offset.getDistance())

    @Test
    fun `starts with the whole picture, which can't be moved`() =
        assertWhole(Zoom().changed(1f, Offset(50f, -50f), size, size))

    @Test
    fun `can be moved as far as the edges once it's larger`() {
        val twice = Zoom().changed(2f, Offset(50f, -50f), size, size)

        assertEquals(Zoom(2f, Offset(50f, -50f)), twice)
        assertEquals(Zoom(2f, Offset(200f, -400f)), twice.changed(1f, Offset(1000f, -1000f), size, size))
    }

    @Test
    fun `stays between the whole picture and eight times as large`() {
        assertEquals(8f, Zoom().changed(20f, Offset.Zero, size, size).scale)
        assertEquals(1f, Zoom().changed(0.1f, Offset.Zero, size, size).scale)
    }

    @Test
    fun `moves back within the edges as it gets smaller`() =
        assertWhole(Zoom(2f, Offset(200f, -400f)).changed(0.5f, Offset.Zero, size, size))

    @Test
    fun `keeps what is between the fingers where it is`() =
        assertEquals(
            Zoom(2f, Offset(100f, -200f)),
            Zoom().changed(2f, Offset.Zero, size, size, around = Offset(100f, 600f)),
        )

    @Test
    fun `zooms in on the middle when it isn't told where`() =
        assertEquals(Zoom(2f, Offset.Zero), Zoom().changed(2f, Offset.Zero, size, size, around = Offset.Unspecified))

    @Test
    fun `keeps a picture with bars above and below it on the screen`() {
        val landscape = IntSize(1280, 800) // 400 by 250 on the screen.

        // Still less high than the screen, so it stays in the middle.
        assertEquals(Zoom(2f, Offset(200f, 0f)), Zoom().changed(2f, Offset(900f, 900f), size, landscape))
        // 3200 by 2000.
        assertEquals(Zoom(8f, Offset(1400f, 600f)), Zoom().changed(8f, Offset(9000f, 9000f), size, landscape))
    }
}
