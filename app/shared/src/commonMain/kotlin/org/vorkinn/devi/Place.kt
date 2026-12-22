package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.github.PullRequest

/** Where the user is in the app: on a tab, or at a pull request or a tablet opened from one. */
internal class Place(
    tab: MutableState<AppTab>,
    environment: MutableState<DeviceEnvironment>,
    openPrId: MutableState<String?>,
    openDeviceId: MutableState<String?>,
) {
    var tab by tab

    /** The one whose tablets and containers show. */
    var environment by environment
    var openPrId by openPrId
    var openDeviceId by openDeviceId

    fun openDevice(devices: List<Device>?) = devices?.find { it.id == openDeviceId && it.environment == environment }

    fun backToTab() {
        openPrId = null
        openDeviceId = null
    }

    fun showContainers(of: DeviceEnvironment) {
        backToTab()
        environment = of
        tab = AppTab.CONTAINERS
    }
}

/** Survives what [rememberSaveable] does. */
@Composable
internal fun rememberPlace(): Place {
    val tab = rememberSaveable { mutableStateOf(AppTab.PULL_REQUESTS) }
    val environment = rememberSaveable { mutableStateOf(DeviceEnvironment.PRODUCTION) }
    val openPrId = rememberSaveable { mutableStateOf<String?>(null) }
    val openDeviceId = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(tab, environment, openPrId, openDeviceId) { Place(tab, environment, openPrId, openDeviceId) }
}

/**
 * Goes back to the tab on the back gesture, and once what is open has left its list: a pull request which has been
 * merged or closed, or a tablet which has been removed. The lists are null until they arrive.
 */
@Composable
internal fun BackToTab(place: Place, prs: List<PullRequest>?, devices: List<Device>?) {
    LaunchedEffect(prs, place.openPrId) {
        if (prs?.none { it.id == place.openPrId } == true) place.openPrId = null
    }
    val openDevice = place.openDevice(devices)
    LaunchedEffect(devices, openDevice) {
        if (devices != null && openDevice == null) place.openDeviceId = null
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = place.openPrId != null || place.openDeviceId != null,
        onBackCompleted = place::backToTab,
    )
}
