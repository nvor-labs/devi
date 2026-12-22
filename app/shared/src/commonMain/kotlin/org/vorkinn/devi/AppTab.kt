package org.vorkinn.devi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_alerts
import devi.app.shared.generated.resources.ic_tab_containers
import devi.app.shared.generated.resources.ic_tab_devices
import devi.app.shared.generated.resources.ic_tab_hosts
import devi.app.shared.generated.resources.ic_tab_pull_requests
import devi.app.shared.generated.resources.ic_tab_releases
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

internal enum class AppTab(val label: String, val icon: DrawableResource) {
    PULL_REQUESTS("Pull requests", Res.drawable.ic_tab_pull_requests),
    DEVICES("Devices", Res.drawable.ic_tab_devices),
    CONTAINERS("Containers", Res.drawable.ic_tab_containers),
    HOSTS("Hosts", Res.drawable.ic_tab_hosts),
    RELEASES("Releases", Res.drawable.ic_tab_releases),
}

/**
 * Shows [content], which is what [selected] has, above the bar which switches between the tabs, and below one with a
 * bell for the alerts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppTabs(
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    onAlertsOpen: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Scaffold(
        modifier,
        topBar = {
            TopAppBar(
                title = { Text("Devi") },
                actions = {
                    IconButton(onClick = onAlertsOpen) { Icon(painterResource(Res.drawable.ic_alerts), "Alerts") }
                },
                // Lower than usual, to leave the lists the room.
                expandedHeight = 48.dp,
            )
        },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selected,
                        onClick = { onSelect(tab) },
                        icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                        label = { TabLabel(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) { content() }
    }
}

/** On one line, which takes a smaller size than usual on a narrow screen or with large text. */
@Composable
private fun TabLabel(text: String, modifier: Modifier = Modifier) {
    val usual = LocalTextStyle.current.fontSize
    Text(
        text,
        modifier,
        autoSize = TextAutoSize.StepBased(minFontSize = usual / 2, maxFontSize = usual),
        maxLines = 1,
    )
}
