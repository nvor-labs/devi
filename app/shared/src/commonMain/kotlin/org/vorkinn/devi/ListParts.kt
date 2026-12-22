package org.vorkinn.devi

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_arrow_back
import org.jetbrains.compose.resources.painterResource
import org.vorkinn.devi.devices.DeviceEnvironment

private val ACCENT_WIDTH = 3.dp
/** How much of the red a row which needs a look is washed in. */
internal const val WASH_ALPHA = 0.08f

/**
 * The bar at the top of a screen. Its own colour and the hairline below it set it apart from what scrolls under it, and
 * give the status bar's icons something to stand out from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeviTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier) {
        TopAppBar(
            title = title,
            navigationIcon = navigationIcon,
            actions = actions,
            expandedHeight = 56.dp,
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
        )
        RowDivider()
    }
}

/** Leads back from a screen, at the start of its [DeviTopAppBar]. */
@Composable
internal fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick, modifier) { Icon(painterResource(Res.drawable.ic_arrow_back), "Back") }
}

/** The hairline between one row and the next, and between a bar and what it borders on. */
@Composable
internal fun RowDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

/** Has a row which needs a look stand out, with a red edge on the left and a faint red wash, and leaves others be. */
internal fun Modifier.attentionRow(flagged: Boolean): Modifier {
    if (!flagged) return this
    return drawBehind {
        drawRect(BAD_COLOR.copy(alpha = WASH_ALPHA))
        drawRect(BAD_COLOR, size = Size(ACCENT_WIDTH.toPx(), size.height))
    }
}

/** Switches between the environments, above the list of what one of them has. */
@Composable
internal fun EnvironmentSwitch(
    selected: DeviceEnvironment,
    onSelect: (DeviceEnvironment) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow, MaterialTheme.shapes.medium)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                .padding(2.dp)
                .selectableGroup()
        ) {
            DeviceEnvironment.entries.forEach { environment ->
                Segment(
                    if (environment == DeviceEnvironment.PRODUCTION) "Prod" else "Dev",
                    selected = environment == selected,
                    onClick = { onSelect(environment) },
                    Modifier.weight(1f),
                )
            }
        }
        RowDivider()
    }
}

@Composable
private fun Segment(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val content = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
        CompositionLocalProvider(LocalContentColor provides content) {
            // The tick, so that which one is chosen doesn't rest on colour alone.
            if (selected) SegmentedButtonDefaults.ActiveIcon()
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** For a list with the newest first, which stays at the top when something new arrives there. */
@Composable
internal fun rememberListStateAtTop(): LazyListState {
    val state = rememberLazyListState()
    // A keyed list keeps its first row in place, which would hide one that moved above it. At the top, stay there.
    // Before the first layout, as when coming back from a pull request, the saved position has yet to be applied.
    SideEffect { if (state.layoutInfo.totalItemsCount > 0 && !state.canScrollBackward) state.requestScrollToItem(0) }
    return state
}

/** A band across the list, which names the rows below it. */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Text(
            text,
            // The heading is the whole band, which is what a screen reader then outlines.
            Modifier.semantics { heading() }
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleSmall,
        )
        RowDivider()
    }
}

/** Says, in the middle of where the rows would be, that there are none and when there would be. */
@Composable
internal fun EmptyNote(title: String, explanation: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 56.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        Text(
            explanation,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** A spinner in the middle of all the room there is, until the first list arrives. */
@Composable
internal fun CenteredLoading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.semantics { contentDescription = "Loading" })
    }
}
