package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment

/**
 * The tablets of [environment], with a switch to the other one.
 *
 * @param devices every environment's, or null until the first list arrives
 * @param onOpen told the ID of the tablet that was tapped
 */
@Composable
fun DeviceList(
    devices: List<Device>?,
    environment: DeviceEnvironment,
    onEnvironmentChange: (DeviceEnvironment) -> Unit,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.System,
    onOpen: (id: String) -> Unit = {},
) {
    val shown =
        remember(devices, environment) {
            devices
                ?.filter { it.environment == environment }
                ?.sortedWith(compareBy(nullsLast()) { device: Device -> device.name?.lowercase() }.thenBy { it.id })
        }
    Column(modifier.fillMaxSize().safeDrawingPadding()) {
        EnvironmentSwitch(environment, onEnvironmentChange, Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp))
        when {
            shown == null ->
                CircularProgressIndicator(Modifier.padding(16.dp).semantics { contentDescription = "Loading" })
            shown.isEmpty() -> NoDevices(environment, Modifier.padding(16.dp))
            // Each environment has its own place in the list.
            else -> key(environment) { DeviceCards(shown, clock, onOpen) }
        }
    }
}

@Composable
private fun DeviceCards(
    devices: List<Device>,
    clock: Clock,
    onOpen: (id: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow(clock)
    LazyColumn(
        modifier,
        rememberLazyListState(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(devices, key = { it.id }) { device -> DeviceCard(device, now, onClick = { onOpen(device.id) }) }
    }
}

@Composable
private fun EnvironmentSwitch(
    selected: DeviceEnvironment,
    onSelect: (DeviceEnvironment) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        DeviceEnvironment.entries.forEachIndexed { index, environment ->
            SegmentedButton(
                selected = environment == selected,
                onClick = { onSelect(environment) },
                shape = SegmentedButtonDefaults.itemShape(index, DeviceEnvironment.entries.size),
            ) {
                Text(if (environment == DeviceEnvironment.PRODUCTION) "Prod" else "Dev")
            }
        }
    }
}

@Composable
private fun NoDevices(environment: DeviceEnvironment, modifier: Modifier = Modifier) {
    val domain = if (environment == DeviceEnvironment.PRODUCTION) "countdown.run" else "countdown.build"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("No tablets in ${environment.inWords().lowercase()}", style = MaterialTheme.typography.titleMedium)
        // The server can't be told apart from one with no tablets when it doesn't follow the environment, or can't.
        Text(
            "Tablets show up here once they report to $domain, at least every 15 minutes. " +
                "Devi's server has to be set up to follow it.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
