package org.vorkinn.devi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceStatus
import org.vorkinn.devi.devices.DeviceVitals

private const val WARM_C = 70
private const val HOT_C = 80

@Composable
fun DeviceCard(device: Device, now: Instant, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth()
                .attentionRow(device.status?.problem != null)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                "${device.version} · ${device.reportAge(now)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                device.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            device.status?.problem?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            FlowRow(
                Modifier.padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                val online = device.isOnline(now)
                OnlineDot(online)
                if (!online) Badge(device.lastSeen(now))
                device.vitals?.let { WarningBadges(it) }
                device.status?.let { StatusBadges(it) }
                device.vitals?.cpuTempC?.let { TemperatureBadge(it) }
            }
        }
        RowDivider()
    }
}

@Composable
internal fun OnlineDot(online: Boolean, modifier: Modifier = Modifier) {
    if (online) StatusDot(GOOD_COLOR, "Online", modifier) else StatusDot(NEUTRAL_COLOR, "Offline", modifier)
}

@Composable
private fun WarningBadges(vitals: DeviceVitals) {
    if (vitals.throttled == true) AlertBadge("Throttled", severe = true)
    if (vitals.underVoltage == true) AlertBadge("Under-voltage", severe = true)
}

@Composable
private fun StatusBadges(status: DeviceStatus) {
    Badge("Tailscale ${status.tailscale.inWords().lowercase()}")
    Badge("Screen ${status.screen.inWords().lowercase()}")
    Badge(status.playerInWords())
}

/** How far the player has come towards playing. */
private fun DeviceStatus.playerInWords() =
    when {
        playing -> "Playing"
        playerActive -> "Player active"
        playerReady -> "Player ready"
        spotifySignedIn -> "Player not ready"
        else -> "Spotify signed out"
    }

@Composable
private fun TemperatureBadge(celsius: Double) {
    // Rounded down, so that it doesn't say 70 before it has the colour for it.
    val text = "${celsius.toInt()} °C"
    if (celsius < WARM_C) Badge(text) else AlertBadge(text, severe = celsius >= HOT_C)
}
