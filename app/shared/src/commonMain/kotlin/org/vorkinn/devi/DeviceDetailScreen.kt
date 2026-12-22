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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.absoluteValue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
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
        topBar = { DeviTopAppBar(title = { device?.let { Text(it.title) } }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        if (device == null) {
            CenteredLoading(Modifier.padding(padding))
        } else {
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
                Report(device, now)
                Actions(device, onScreenshot, onCheckForUpdate, clock)
                device.status?.let { Status(it) }
                device.vitals?.let { Vitals(it) }
            }
        }
    }
}

@Composable
private fun ColumnScope.Report(device: Device, now: Instant) {
    val online = device.isOnline(now)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OnlineDot(online)
        Text(if (online) "Online" else device.lastSeen(now), style = MaterialTheme.typography.titleMedium)
    }
    RowDivider()
    Field("ID", device.id)
    Field("Environment", device.environment.inWords())
    Field("Version", device.version)
    Field("Last report", "${device.receivedAt.inLocalDateAndTime()} (${device.reportAge(now)})")
    if (device.status == null || device.vitals == null) {
        // With what it did report rather than at the end, where it would read as what came of an action.
        Text(
            "This tablet's version is too old to report more",
            Modifier.padding(16.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        RowDivider()
    }
}

/** What can be asked of the tablet, one above the other as each says under itself what came of it. */
@Composable
private fun ColumnScope.Actions(
    device: Device,
    onScreenshot: suspend (id: String) -> ScreenshotResult,
    onCheckForUpdate: suspend (id: String) -> UpdateResult,
    clock: Clock,
) {
    SectionTitle("Actions")
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Each tablet has its own, and what is still being asked of another is dropped.
        key(device.id) {
            ScreenshotSection(device, onScreenshot, clock)
            UpdateSection(device, onCheckForUpdate)
        }
    }
    RowDivider()
}

@Composable
private fun ColumnScope.Status(status: DeviceStatus) {
    SectionTitle("Status")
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
    SectionTitle("Vitals")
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
    val text = MaterialTheme.typography.bodyMedium
    Column(modifier.fillMaxWidth()) {
        Row(
            // Read out as one, rather than all the labels apart from their values.
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = text)
            Text(
                value ?: "Unknown",
                Modifier.weight(1f),
                color = if (alert) MaterialTheme.colorScheme.error else Color.Unspecified,
                textAlign = TextAlign.End,
                // Figures of one width, so that they line up from one row to the next.
                style = text.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
            )
        }
        RowDivider()
    }
}

private fun Boolean.inWords() = if (this) "Yes" else "No"

private fun Long.megabytesInWords() =
    if (this < MB_PER_GB) "$this MB" else "${this / MB_PER_GB}.${this % MB_PER_GB / MB_PER_TENTH_OF_GB} GB"
