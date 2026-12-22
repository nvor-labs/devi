package org.vorkinn.devi

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
        EnvironmentSwitch(environment, onEnvironmentChange)
        if (shown == null) {
            CenteredLoading()
        } else {
            // Each environment has its own place in the list.
            key(environment) { Cards(shown, environment, clock, onOpen) }
        }
    }
}

@Composable
private fun Cards(
    devices: List<Device>,
    environment: DeviceEnvironment,
    clock: Clock,
    onOpen: (id: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow(clock)
    LazyColumn(modifier, rememberLazyListState(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (devices.isEmpty()) item { NoDevices(environment) }
        items(devices, key = { it.id }) { device -> DeviceCard(device, now, onClick = { onOpen(device.id) }) }
    }
}

@Composable
private fun NoDevices(environment: DeviceEnvironment, modifier: Modifier = Modifier) {
    val domain = if (environment == DeviceEnvironment.PRODUCTION) "countdown.run" else "countdown.build"
    // An environment which the server doesn't follow, or can't reach, looks the same as one without tablets.
    EmptyNote("No tablets here yet", "Tablets show up here once they report to $domain.", modifier)
}
