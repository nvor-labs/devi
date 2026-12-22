package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlin.time.Instant
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment

/**
 * The tablets of [environment] and the containers on its host, with a switch to the other one.
 *
 * @param devices every environment's, or null until the first list arrives
 * @param containers every environment's, or null until the first list arrives, which doesn't hold up the tablets
 * @param onOpen told the ID of the tablet that was tapped
 */
@Composable
fun DeviceList(
    devices: List<Device>?,
    containers: List<Container>?,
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
    val hosts =
        remember(containers, environment) {
            containers
                ?.filter { it.environment == environment }
                ?.sortedWith(compareBy({ it.host }, { !it.needsALook }, { it.name }))
                ?.groupBy { it.host }
        }
    Column(modifier.fillMaxSize().safeDrawingPadding()) {
        EnvironmentSwitch(environment, onEnvironmentChange, Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp))
        if (shown == null) {
            CircularProgressIndicator(Modifier.padding(16.dp).semantics { contentDescription = "Loading" })
        } else {
            // Each environment has its own place in the list.
            key(environment) { Cards(shown, hosts, environment, clock, onOpen) }
        }
    }
}

/** @param hosts the containers of each host, or null until they arrive */
@Composable
private fun Cards(
    devices: List<Device>,
    hosts: Map<String, List<Container>>?,
    environment: DeviceEnvironment,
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
        item { SectionTitle("Tablets") }
        if (devices.isEmpty()) item { NoDevices(environment) }
        items(devices, key = { it.id }) { device -> DeviceCard(device, now, onClick = { onOpen(device.id) }) }
        hosts?.let { containerCards(it, now) }
    }
}

private fun LazyListScope.containerCards(hosts: Map<String, List<Container>>, now: Instant) {
    if (hosts.isEmpty()) {
        item { SectionTitle("Containers", Modifier.padding(top = 8.dp)) }
        item { EmptyNote("No containers here right now", "A host's containers show up here while it reports them.") }
    }
    hosts.forEach { (host, containers) ->
        item { SectionTitle("Containers on $host", Modifier.padding(top = 8.dp)) }
        items(containers, key = { "$host/${it.name}" }) { ContainerCard(it, now) }
    }
}

@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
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
    // An environment which the server doesn't follow, or can't reach, looks the same as one without tablets.
    EmptyNote("No tablets here yet", "Tablets show up here once they report to $domain.", modifier)
}

@Composable
internal fun EmptyNote(title: String, explanation: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            explanation,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
