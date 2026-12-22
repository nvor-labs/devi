package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.github.PullRequest

/** Where the user is in the app: on a tab, at the alerts, or at a pull request or a tablet opened from there. */
internal class Place(
    tab: MutableState<AppTab>,
    environment: MutableState<DeviceEnvironment>,
    openPrId: MutableState<String?>,
    openDeviceId: MutableState<String?>,
    alertsOpen: MutableState<Boolean>,
) {
    var tab by tab

    /** The one whose tablets and containers show. */
    var environment by environment
    var openPrId by openPrId
    var openDeviceId by openDeviceId

    /** A pull request opened from the alerts shows on top of them. */
    var alertsOpen by alertsOpen

    fun openDevice(devices: List<Device>?) = devices?.find { it.id == openDeviceId && it.environment == environment }

    /** To where the user came from: the alerts if that's where they opened a pull request, or else the tab. */
    fun back() {
        if (openPrId == null && openDeviceId == null) alertsOpen = false
        openPrId = null
        openDeviceId = null
    }

    fun show(destination: Destination) {
        openPrId = null
        openDeviceId = null
        when (destination) {
            is Destination.Containers -> {
                alertsOpen = false
                environment = destination.environment
                tab = AppTab.CONTAINERS
            }
            Destination.Alerts,
            is Destination.Answer -> alertsOpen = true
        }
    }
}

/** Survives what [rememberSaveable] does. */
@Composable
internal fun rememberPlace(): Place {
    val tab = rememberSaveable { mutableStateOf(AppTab.PULL_REQUESTS) }
    val environment = rememberSaveable { mutableStateOf(DeviceEnvironment.PRODUCTION) }
    val openPrId = rememberSaveable { mutableStateOf<String?>(null) }
    val openDeviceId = rememberSaveable { mutableStateOf<String?>(null) }
    val alertsOpen = rememberSaveable { mutableStateOf(false) }
    return remember(tab, environment, openPrId, openDeviceId, alertsOpen) {
        Place(tab, environment, openPrId, openDeviceId, alertsOpen)
    }
}

/**
 * Goes back on the back gesture, and once what is open has left its list: a pull request which has been merged or
 * closed, or a tablet which has been removed. The lists are null until they arrive.
 */
@Composable
internal fun GoBack(place: Place, prs: List<PullRequest>?, devices: List<Device>?) {
    LaunchedEffect(prs, place.openPrId) {
        if (prs?.none { it.id == place.openPrId } == true) place.openPrId = null
    }
    val openDevice = place.openDevice(devices)
    LaunchedEffect(devices, openDevice) {
        if (devices != null && openDevice == null) place.openDeviceId = null
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = place.openPrId != null || place.openDeviceId != null || place.alertsOpen,
        onBackCompleted = place::back,
    )
}

/**
 * Goes to [destination] if there is one, in place of whatever shows, and then calls [onShow]. An answer tapped on the
 * phone's notification is given on the way.
 */
@Composable
internal fun GoTo(place: Place, destination: Destination?, answers: Answers, onShow: () -> Unit) {
    val currentOnShow by rememberUpdatedState(onShow)
    LaunchedEffect(place, destination) {
        if (destination != null) {
            if (destination is Destination.Answer) answers.give(destination.id, destination.choice)
            place.show(destination)
            currentOnShow()
        }
    }
}
