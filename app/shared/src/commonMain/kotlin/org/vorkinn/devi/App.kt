package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.github.PullRequest

/**
 * @param containersOf the environment whose containers to show instead of whatever shows now, or null to leave it
 * @param onContainersShow called once they do
 */
@Composable
fun App(client: DeviClient, containersOf: DeviceEnvironment? = null, onContainersShow: () -> Unit = {}) {
    val place = rememberPlace()
    val prsFlow = remember { client.pullRequests() }
    // Null until the first list arrives.
    val prs by prsFlow.collectAsStateWithLifecycle<List<PullRequest>?>(initialValue = null)
    val devices by rememberFollowed(client, follow = place.tab == AppTab.DEVICES) { devices() }
    val containers by rememberFollowed(client, follow = place.tab == AppTab.CONTAINERS) { containers() }
    val hosts by rememberFollowed(client, follow = place.tab == AppTab.HOSTS) { hosts() }
    val projects by rememberFollowed(client, follow = place.tab == AppTab.RELEASES) { projects() }
    // Keeps each list's scroll position while something else shows.
    val screens = rememberSaveableStateHolder()
    // Leaving a screen mustn't cancel what the user has confirmed on it, so merges, releases and promotions run here.
    val confirmed = rememberCoroutineScope()
    val starts = remember { Starts(confirmed, client::release, client::promote) }
    val restarts = rememberRestarts(client)

    BackToTab(place, prs, devices)
    val currentOnContainersShow by rememberUpdatedState(onContainersShow)
    LaunchedEffect(containersOf) {
        if (containersOf != null) {
            place.showContainers(containersOf)
            currentOnContainersShow()
        }
    }

    val prId = place.openPrId
    when {
        prId != null ->
            OpenPullRequest(
                prId,
                listEntry = prs?.find { it.id == prId },
                fetch = client::pullRequestDetail,
                onMerge = { id, headRefOid -> confirmed.async { client.merge(id, headRefOid) }.await() },
                onBack = place::backToTab,
            )
        place.openDeviceId != null -> DeviceDetailScreen(place.openDevice(devices), onBack = place::backToTab)
        else ->
            AppTabs(place.tab, onSelect = { place.tab = it }) {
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
                        AppTab.RELEASES -> ReleaseList(projects, starts)
                    }
                }
            }
    }
}

/**
 * What the server last sent of [list], null until the first one arrives. Without [follow] it stays as it was last
 * known, so that there is something to come back to and no connection meanwhile.
 */
@Composable
private fun <T> rememberFollowed(
    client: DeviClient,
    follow: Boolean,
    list: DeviClient.() -> Flow<List<T>>,
): State<List<T>?> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState<List<T>?>(null, client, follow, lifecycle) {
        if (follow) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { client.list().collect { value = it } }
    }
}
