package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.vorkinn.devi.releases.StartResult

/**
 * A button which starts something, with what there is to say about that below it.
 *
 * @param last the last time it was started, or null if it hasn't been
 * @param started says that the last time has started, or null once that's plain to see
 * @param disabledReason why it can't be started now, or null if it can
 */
@Composable
internal fun StartButton(
    label: String,
    last: Start?,
    started: String?,
    disabledReason: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sending = last?.sending == true
    Column(modifier) {
        Button(onClick, Modifier.fillMaxWidth(), enabled = !sending && disabledReason == null) {
            Text(if (sending) "Starting…" else label)
        }
        if (disabledReason != null) Text(disabledReason, style = MaterialTheme.typography.bodySmall)
        if (started != null) Text(started, style = MaterialTheme.typography.bodySmall)
        val refusal = (last?.result as? StartResult.Refused)?.reason
        if (refusal != null && refusal != disabledReason) {
            Text(refusal, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** A version to pick, with a [note] on it. */
internal data class VersionOption(val tag: String, val note: String)

/**
 * Asks which version to [action], and to confirm it.
 *
 * @param action what the button is called
 * @param preselected the [VersionOption.tag] which is picked to begin with
 * @param explanation what there is to know first, above the options as those may not all fit
 */
@Composable
internal fun StartDialog(
    action: String,
    options: List<VersionOption>,
    preselected: String,
    onConfirm: (tag: String) -> Unit,
    onDismiss: () -> Unit,
    explanation: @Composable ColumnScope.() -> Unit,
) {
    var picked by remember { mutableStateOf(preselected) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onConfirm(picked) }) { Text("$action $picked") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        title = { Text("$action?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                explanation()
                Column(Modifier.selectableGroup()) {
                    options.forEach { VersionRow(it, selected = it.tag == picked, onSelect = { picked = it.tag }) }
                }
            }
        },
    )
}

@Composable
private fun VersionRow(option: VersionOption, selected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Column {
            Text(option.tag, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge)
            Text(option.note, style = MaterialTheme.typography.bodySmall)
        }
    }
}
