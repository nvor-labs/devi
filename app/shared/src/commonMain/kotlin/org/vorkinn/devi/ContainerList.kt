package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.devices.DeviceEnvironment

/**
 * The containers on [environment]'s host, with a switch to the other one.
 *
 * @param containers every environment's, or null until the first list arrives
 */
@Composable
fun ContainerList(
    containers: List<Container>?,
    environment: DeviceEnvironment,
    onEnvironmentChange: (DeviceEnvironment) -> Unit,
    restarts: Restarts,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.System,
) {
    val hosts =
        remember(containers, environment) {
            containers
                ?.filter { it.environment == environment }
                ?.sortedWith(compareBy({ it.host }, { !it.needsALook }, { it.name }))
                ?.groupBy { it.host }
        }
    Column(modifier.fillMaxSize().safeDrawingPadding()) {
        EnvironmentSwitch(environment, onEnvironmentChange, Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp))
        if (hosts == null) {
            CircularProgressIndicator(Modifier.padding(16.dp).semantics { contentDescription = "Loading" })
        } else {
            // Each environment has its own place in the list.
            key(environment) { ContainerCards(hosts, restarts, clock) }
        }
    }
}

/** @param hosts the containers of each host */
@Composable
private fun ContainerCards(
    hosts: Map<String, List<Container>>,
    restarts: Restarts,
    clock: Clock,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow(clock)
    LazyColumn(
        modifier,
        rememberLazyListState(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (hosts.isEmpty()) {
            // An environment which the server doesn't follow, or can't reach, looks the same as one without containers.
            item {
                EmptyNote("No containers here right now", "A host's containers show up here while it reports them.")
            }
        }
        hosts.forEach { (host, containers) ->
            item { SectionTitle("Containers on $host") }
            items(containers, key = { "$host/${it.name}" }) {
                ContainerCard(it, now, restarts[it], onRestart = { restarts.start(it) })
            }
        }
    }
}
