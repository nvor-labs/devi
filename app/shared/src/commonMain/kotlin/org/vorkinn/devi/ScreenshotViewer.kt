package org.vorkinn.devi

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_close
import org.jetbrains.compose.resources.painterResource

private const val MAX_SCALE = 8f

/**
 * Shows [image] on the whole screen, where two fingers zoom in on it.
 *
 * @param saving null if it can't be saved on this phone
 */
@Composable
internal fun ScreenshotViewer(image: ImageBitmap, description: String, saving: Saving?, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        var size by remember { mutableStateOf(IntSize.Zero) }
        var zoom by remember { mutableStateOf(Zoom()) }
        val gestures = rememberTransformableState { centroid, scale, pan, _ ->
            zoom = zoom.changed(scale, pan, size, IntSize(image.width, image.height), centroid)
        }
        Box(Modifier.fillMaxSize().background(Color.Black).onSizeChanged { size = it }.transformable(gestures)) {
            Image(
                image,
                description,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom.scale
                    scaleY = zoom.scale
                    translationX = zoom.offset.x
                    translationY = zoom.offset.y
                },
            )
            if (saving != null) SaveButton(saving, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
            IconButton(onClose, Modifier.align(Alignment.TopEnd).safeDrawingPadding()) {
                Icon(painterResource(Res.drawable.ic_close), "Close", tint = Color.White)
            }
        }
    }
}

@Composable
private fun SaveButton(saving: Saving, modifier: Modifier = Modifier) {
    val state = saving.state
    Column(modifier.padding(16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        if (state == Saving.State.FAILED) Text("Couldn't save the picture", color = Color.White)
        // Its disabled colours are for the theme's background, not for black.
        FilledTonalButton(
            saving::start,
            enabled = state == Saving.State.NOT_SAVED || state == Saving.State.FAILED,
            colors =
                ButtonDefaults.filledTonalButtonColors(
                    disabledContainerColor = Color.DarkGray,
                    disabledContentColor = Color.White,
                ),
        ) {
            Text(
                when (state) {
                    Saving.State.NOT_SAVED,
                    Saving.State.FAILED -> "Save"
                    Saving.State.SAVING -> "Saving…"
                    Saving.State.SAVED -> "Saved"
                }
            )
        }
    }
}

/**
 * How a picture is zoomed in on.
 *
 * @param offset how far its middle is from the middle of the screen
 */
internal data class Zoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    /**
     * This after a gesture on a [screen], whose edges the ones of a larger [picture] can't move away from.
     *
     * @param picture its own size, before it's fitted to the screen
     * @param around the point on the screen to zoom in on or out from, or unspecified for the middle
     */
    fun changed(
        scaleBy: Float,
        moveBy: Offset,
        screen: IntSize,
        picture: IntSize,
        around: Offset = Offset.Unspecified,
    ): Zoom {
        val newScale = (scale * scaleBy).coerceIn(1f, MAX_SCALE)
        val fixed = if (around.isSpecified) around - screen.center.toOffset() else Offset.Zero
        val moved = fixed - (fixed - offset) * (newScale / scale) + moveBy
        val fitted = newScale * minOf(screen.width.toFloat() / picture.width, screen.height.toFloat() / picture.height)
        val maxX = ((picture.width * fitted - screen.width) / 2).coerceAtLeast(0f)
        val maxY = ((picture.height * fitted - screen.height) / 2).coerceAtLeast(0f)
        return Zoom(newScale, Offset(moved.x.coerceIn(-maxX, maxX), moved.y.coerceIn(-maxY, maxY)))
    }
}
