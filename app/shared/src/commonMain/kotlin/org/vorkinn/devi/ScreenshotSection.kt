package org.vorkinn.devi

import androidx.compose.foundation.Image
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
    class Picture(val image: ImageBitmap, val takenAt: Instant) : Shown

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
        OutlinedButton(take, Modifier.fillMaxWidth(), enabled = !taking) {
            Text(if (taking) "Taking screenshot…" else "Take screenshot")
        }
        when (val last = shown) {
            is Shown.Picture -> Picture(last, "Screenshot of ${device.title}")
            is Shown.Problem -> Text(last.reason, color = MaterialTheme.colorScheme.error)
            null -> {}
        }
    }
}

@Composable
private fun Picture(picture: Shown.Picture, description: String, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Image(
            picture.image,
            description,
            Modifier.fillMaxWidth().clickable(onClickLabel = "Show full screen") { open = true },
            contentScale = ContentScale.FillWidth,
        )
        Text(
            "Taken ${picture.takenAt.inLocalTime()}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
        )
    }
    if (open) ScreenshotViewer(picture.image, description, onClose = { open = false })
}

private suspend fun ScreenshotResult.toShown(clock: Clock): Shown =
    when (this) {
        is ScreenshotResult.Refused -> Shown.Problem(reason)
        is ScreenshotResult.Taken -> {
            val takenAt = clock.now()
            withContext(Dispatchers.Default) { png.toImageOrNull() }?.let { Shown.Picture(it, takenAt) }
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
