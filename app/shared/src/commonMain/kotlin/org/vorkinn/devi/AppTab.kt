package org.vorkinn.devi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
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
        topBar = { DeviTopAppBar(title = { Brand() }, actions = { AlertsButton(onAlertsOpen) }) },
        bottomBar = { TabBar(selected, onSelect) },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) { content() }
    }
}

/** The app's name beside a dot in the launcher icon's colours. It stays the same on every tab. */
@Composable
private fun Brand(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(Brush.linearGradient(listOf(BRAND_CYAN, BRAND_VIOLET)), CircleShape))
        Text("Devi")
    }
}

@Composable
private fun AlertsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalIconButton(
        onClick,
        modifier.padding(end = 4.dp),
        shape = MaterialTheme.shapes.medium,
        colors =
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        Icon(painterResource(Res.drawable.ic_alerts), "Alerts")
    }
}

@Composable
private fun TabBar(selected: AppTab, onSelect: (AppTab) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        RowDivider()
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
            val colors =
                NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            AppTab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                    label = { TabLabel(tab.label) },
                    colors = colors,
                )
            }
        }
    }
}

/** On one line, which takes a smaller size than usual on a narrow screen or with large text. */
@Composable
private fun TabLabel(text: String, modifier: Modifier = Modifier) {
    val usual = LocalTextStyle.current.fontSize
    Text(
        text,
        // Clear of the neighbouring labels and of the screen's edge.
        modifier.padding(horizontal = 2.dp),
        autoSize = TextAutoSize.StepBased(minFontSize = usual / 2, maxFontSize = usual),
        maxLines = 1,
    )
}
