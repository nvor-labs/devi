package org.vorkinn.devi

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.github.PullRequest

/**
 * @param destination what to show instead of whatever shows now, or null to leave it
 * @param onDestinationShow called once it does
 */
@Composable
fun App(
    client: DeviClient,
    modifier: Modifier = Modifier,
    destination: Destination? = null,
    onDestinationShow: () -> Unit = {},
) {
    DeviTheme {
        Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Screens(client, destination, onDestinationShow)
        }
    }
}

/** Whichever screen the user's taps and [destination] lead to. */
@Composable
private fun Screens(client: DeviClient, destination: Destination?, onDestinationShow: () -> Unit) {
    val place = rememberPlace()
    val prsFlow = remember { client.pullRequests() }
    // Null until the first list arrives.
    val prs by prsFlow.collectAsStateWithLifecycle<List<PullRequest>?>(initialValue = null)
    val devices by rememberFollowed(client, follow = place.tab == AppTab.DEVICES) { devices.all() }
    val containers by rememberFollowed(client, follow = place.tab == AppTab.CONTAINERS) { containers() }
    val hosts by rememberFollowed(client, follow = place.tab == AppTab.HOSTS) { hosts() }
    val projects by rememberFollowed(client, follow = place.tab == AppTab.RELEASES) { projects() }
    val jobs by rememberFollowed(client, follow = place.tab == AppTab.RELEASES) { jobs() }
    val alerts by rememberFollowed(client, follow = place.alertsOpen) { notifications.latest() }
    // Keeps each list's scroll position while something else shows.
    val screens = rememberSaveableStateHolder()
    // Leaving a screen mustn't cancel what the user has confirmed on it, so merges, releases and promotions run here.
    val confirmed = rememberCoroutineScope()
    val starts = remember { Starts(confirmed, client::release, client::promote) }
    val restarts = rememberRestarts(client)
    val answers = rememberAnswers(client)

    GoBack(place, prs, devices)
    GoTo(place, destination, answers, onDestinationShow)

    val prId = place.openPrId
    when {
        prId != null ->
            OpenPullRequest(
                prId,
                listEntry = prs?.find { it.id == prId },
                fetch = client::pullRequestDetail,
                onMerge = { id, headRefOid -> confirmed.async { client.merge(id, headRefOid) }.await() },
                onBack = place::back,
            )
        place.openDeviceId != null ->
            DeviceDetailScreen(
                place.openDevice(devices),
                onBack = place::back,
                onScreenshot = client.devices::screenshot,
                onCheckForUpdate = client.devices::checkForUpdate,
            )
        place.alertsOpen -> OpenAlerts(alerts, prs, place, answers)
        else ->
            AppTabs(place.tab, onSelect = { place.tab = it }, onAlertsOpen = { place.show(Destination.Alerts) }) {
                screens.SaveableStateProvider(place.tab) {
                    val environment = place.environment
                    val onEnvironmentChange = { chosen: DeviceEnvironment -> place.environment = chosen }
                    when (place.tab) {
                        AppTab.PULL_REQUESTS -> PullRequestList(prs.orEmpty(), onOpen = { place.openPrId = it })
                        AppTab.DEVICES ->
                            DeviceList(
                                devices,
                                environment,
                                onEnvironmentChange,
                                onOpen = { place.openDeviceId = it },
                            )
                        AppTab.CONTAINERS -> ContainerList(containers, environment, onEnvironmentChange, restarts)
                        AppTab.HOSTS -> HostList(hosts)
                        AppTab.RELEASES -> ReleaseList(projects, jobs.orEmpty(), starts)
                    }
                }
            }
    }
}

/**
 * What the server last sent of [flow], null until the first one arrives. Without [follow] it stays as it was last
 * known, so that there is something to come back to and no connection meanwhile.
 */
@Composable
private fun <T> rememberFollowed(
    client: DeviClient,
    follow: Boolean,
    flow: DeviClient.() -> Flow<T>,
): State<T?> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState<T?>(null, client, follow, lifecycle) {
        if (follow) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { client.flow().collect { value = it } }
    }
}
