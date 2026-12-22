package org.vorkinn.devi

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.ScreenshotResult

private sealed interface Shown {
    class Picture(val image: ImageBitmap, val png: ByteArray, val takenAt: Instant) : Shown

    class Problem(val reason: String) : Shown
}

/**
 * Takes a picture of what [device] shows, and shows the last one for as long as this is part of the composition.
 *
 * @param onScreenshot takes the picture of the tablet with an ID
 */
@Composable
internal fun ScreenshotSection(
    device: Device,
    onScreenshot: suspend (id: String) -> ScreenshotResult,
    clock: Clock,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var taking by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf<Shown?>(null) }
    val take: () -> Unit = {
        taking = true
        scope.launch {
            shown = onScreenshot(device.id).toShown(clock)
            taking = false
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(take, Modifier.fillMaxWidth(), enabled = !taking, shape = MaterialTheme.shapes.medium) {
            Text(if (taking) "Taking screenshot…" else "Take screenshot")
        }
        when (val last = shown) {
            is Shown.Picture -> Picture(last, device.title)
            is Shown.Problem ->
                Text(last.reason, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            null -> {}
        }
    }
}

@Composable
private fun Picture(picture: Shown.Picture, title: String, modifier: Modifier = Modifier) {
    val description = "Screenshot of $title"
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val shape = MaterialTheme.shapes.small
        Image(
            picture.image,
            description,
            // The hairline shows where a picture as dark or as light as the screen ends.
            Modifier.fillMaxWidth()
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                .clickable(onClickLabel = "Show full screen", onClick = { open = true }),
            contentScale = ContentScale.FillWidth,
        )
        Text(
            "Taken ${picture.takenAt.inLocalTime()}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
        )
    }
    val saving = rememberSaving(picture, title)
    if (open) ScreenshotViewer(picture.image, description, saving, onClose = { open = false })
}

/** Null if [picture] can't be saved on this phone. Closing the picture neither stops nor forgets it. */
@Composable
private fun rememberSaving(picture: Shown.Picture, title: String): Saving? {
    val gallery = rememberGallery() ?: return null
    val scope = rememberCoroutineScope()
    return remember(picture, gallery) { Saving(scope) { gallery.save(picture.png, title, picture.takenAt) } }
}

private suspend fun ScreenshotResult.toShown(clock: Clock): Shown =
    when (this) {
        is ScreenshotResult.Refused -> Shown.Problem(reason)
        is ScreenshotResult.Taken -> {
            val takenAt = clock.now()
            withContext(Dispatchers.Default) { png.toImageOrNull() }?.let { Shown.Picture(it, png, takenAt) }
                ?: Shown.Problem("The picture couldn't be read")
        }
    }

@Suppress("TooGenericExceptionCaught", "SwallowedException") // Each platform fails in its own way.
private fun ByteArray.toImageOrNull(): ImageBitmap? =
    try {
        decodeToImageBitmap()
    } catch (e: Exception) {
        null
    }
