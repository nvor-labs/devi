package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.vorkinn.devi.devices.DeviceEnvironment

@Composable
internal fun EnvironmentSwitch(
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

/** For a list with the newest first, which stays at the top when something new arrives there. */
@Composable
internal fun rememberListStateAtTop(): LazyListState {
    val state = rememberLazyListState()
    // A keyed list keeps its first card in place, which would hide one that moved above it. At the top, stay there.
    // Before the first layout, as when coming back from a pull request, the saved position has yet to be applied.
    SideEffect { if (state.layoutInfo.totalItemsCount > 0 && !state.canScrollBackward) state.requestScrollToItem(0) }
    return state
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
