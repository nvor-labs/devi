package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_arrow_back
import kotlin.math.absoluteValue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.jetbrains.compose.resources.painterResource
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceStatus
import org.vorkinn.devi.devices.DeviceVitals
import org.vorkinn.devi.devices.ScreenshotResult
import org.vorkinn.devi.devices.UpdateResult

private const val MB_PER_GB = 1000
private const val MB_PER_TENTH_OF_GB = 100

/**
 * Everything a tablet has reported.
 *
 * @param device null until the first list arrives
 * @param onScreenshot takes a picture of the screen of the tablet with an ID
 * @param onCheckForUpdate has the tablet with an ID check for an update, and install it
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    device: Device?,
    onBack: () -> Unit,
    onScreenshot: suspend (id: String) -> ScreenshotResult,
    onCheckForUpdate: suspend (id: String) -> UpdateResult,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.System,
) {
    val now by rememberNow(clock)
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { device?.let { Text(it.title) } },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(Res.drawable.ic_arrow_back), "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (device == null) {
                CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading" })
            } else {
                Report(device, now)
                // Each tablet has its own, and what is still being asked of another is dropped.
                key(device.id) {
                    ScreenshotSection(device, onScreenshot, clock)
                    UpdateSection(device, onCheckForUpdate)
                }
                device.status?.let { Status(it) }
                device.vitals?.let { Vitals(it) }
                if (device.status == null || device.vitals == null) {
                    HorizontalDivider()
                    Text(
                        "This tablet's version is too old to report more",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Report(device: Device, now: Instant) {
    val online = device.isOnline(now)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OnlineDot(online)
        Text(if (online) "Online" else device.lastSeen(now), style = MaterialTheme.typography.titleMedium)
    }
    Field("ID", device.id)
    Field("Environment", device.environment.inWords())
    Field("Version", device.version)
    Field("Last report", "${device.receivedAt.inLocalDateAndTime()} (${device.reportAge(now)})")
}

@Composable
private fun ColumnScope.Status(status: DeviceStatus) {
    HorizontalDivider()
    Field("Problem", status.problem ?: "None", alert = status.problem != null)
    Field("Spotify", if (status.spotifySignedIn) "Signed in" else "Signed out")
    Field("Player", if (status.playerReady) "Ready" else "Not ready")
    Field("Active player", status.playerActive.inWords())
    Field("Playing", status.playing.inWords())
    Field("Spotify plays on", status.activeDevice ?: "Nothing")
    Field("Sonos group", status.sonosGroup ?: "None")
    Field("Screen", status.screen.inWords())
    Field("Tailscale", status.tailscale.inWords())
}

@Composable
private fun ColumnScope.Vitals(vitals: DeviceVitals) {
    HorizontalDivider()
    Field("CPU temperature", vitals.cpuTempC?.let { "$it °C" })
    Field("Throttled", vitals.throttled?.inWords(), alert = vitals.throttled == true)
    Field("Under-voltage", vitals.underVoltage?.inWords(), alert = vitals.underVoltage == true)
    Field("Uptime", vitals.uptimeS?.seconds?.inWords())
    Field("Free disk", vitals.diskFreeMb?.megabytesInWords())
    Field("Available memory", vitals.memoryAvailableMb?.megabytesInWords())
    Field("Wi-Fi signal", vitals.wifiRssiDbm?.let { "${if (it < 0) "−" else ""}${it.absoluteValue} dBm" })
}

/** @param value null if the tablet couldn't tell */
@Composable
private fun Field(label: String, value: String?, modifier: Modifier = Modifier, alert: Boolean = false) {
    Row(
        // Read out as one, rather than all the labels apart from their values.
        modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value ?: "Unknown",
            Modifier.weight(1f),
            color = if (alert) MaterialTheme.colorScheme.error else Color.Unspecified,
            textAlign = TextAlign.End,
        )
    }
}

private fun Boolean.inWords() = if (this) "Yes" else "No"

private fun Long.megabytesInWords() =
    if (this < MB_PER_GB) "$this MB" else "${this / MB_PER_GB}.${this % MB_PER_GB / MB_PER_TENTH_OF_GB} GB"
