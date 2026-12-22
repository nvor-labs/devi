package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.github.PullRequest

@Composable
fun App(client: DeviClient) {
    val prsFlow = remember { client.pullRequests() }
    // Null until the first list arrives.
    val prs by prsFlow.collectAsStateWithLifecycle<List<PullRequest>?>(initialValue = null)
    var openPrId by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(AppTab.PULL_REQUESTS) }
    val devices by rememberFollowed(client, follow = tab == AppTab.DEVICES) { devices() }
    val containers by rememberFollowed(client, follow = tab == AppTab.DEVICES) { containers() }
    val projects by rememberFollowed(client, follow = tab == AppTab.RELEASES) { projects() }
    var openDeviceId by rememberSaveable { mutableStateOf<String?>(null) }
    var environment by rememberSaveable { mutableStateOf(DeviceEnvironment.PRODUCTION) }
    // Keeps each list's scroll position while something else shows.
    val screens = rememberSaveableStateHolder()
    // Leaving a screen mustn't cancel what the user has confirmed on it, so merges, releases and promotions run here.
    val confirmed = rememberCoroutineScope()
    val starts = remember { Starts(confirmed, client::release, client::promote) }

    // A pull request which has been merged or closed leaves the list, as does a tablet which has been removed.
    LaunchedEffect(prs, openPrId) {
        if (prs?.none { it.id == openPrId } == true) openPrId = null
    }
    val openDevice = devices?.find { it.id == openDeviceId && it.environment == environment }
    LaunchedEffect(devices, openDevice) {
        if (devices != null && openDevice == null) openDeviceId = null
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = openPrId != null || openDeviceId != null,
        onBackCompleted = {
            openPrId = null
            openDeviceId = null
        },
    )

    val prId = openPrId
    when {
        prId != null ->
            OpenPullRequest(
                prId,
                listEntry = prs?.find { it.id == prId },
                fetch = client::pullRequestDetail,
                onMerge = { id, headRefOid -> confirmed.async { client.merge(id, headRefOid) }.await() },
                onBack = { openPrId = null },
            )
        openDeviceId != null -> DeviceDetailScreen(openDevice, onBack = { openDeviceId = null })
        else ->
            AppTabs(tab, onSelect = { tab = it }) {
                screens.SaveableStateProvider(tab) {
                    when (tab) {
                        AppTab.PULL_REQUESTS -> PullRequestList(prs.orEmpty(), onOpen = { openPrId = it })
                        AppTab.DEVICES ->
                            DeviceList(
                                devices,
                                containers,
                                environment,
                                onEnvironmentChange = { environment = it },
                                onOpen = { openDeviceId = it },
                            )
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
