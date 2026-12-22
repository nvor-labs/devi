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
import androidx.compose.material3.FilledTonalButton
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
 * @param sending whether the last time it was started is still being sent
 * @param showNotes false where the [notes] are shown elsewhere
 * @param tonal for a button which matters less than the one beside it
 */
@Composable
internal fun StartButton(
    label: String,
    sending: Boolean,
    notes: StartNotes,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showNotes: Boolean = true,
    tonal: Boolean = false,
) {
    val text = if (sending) "Starting…" else label
    val enabled = !sending && notes.disabledReason == null
    val shape = MaterialTheme.shapes.medium
    Column(modifier) {
        if (tonal) {
            FilledTonalButton(onClick, Modifier.fillMaxWidth(), enabled = enabled, shape = shape) { Text(text) }
        } else {
            Button(onClick, Modifier.fillMaxWidth(), enabled = enabled, shape = shape) { Text(text) }
        }
        if (showNotes) StartNotesText(notes)
    }
}

/** What the [notes] say, one below the other, and nothing at all if they say nothing. */
@Composable
internal fun StartNotesText(notes: StartNotes, modifier: Modifier = Modifier) {
    if (notes.isEmpty) return
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.bodySmall
    Column(modifier) {
        notes.disabledReason?.let { Text(it, color = quiet, style = style) }
        notes.started?.let { Text(it, color = quiet, style = style) }
        notes.refusal?.let { Text(it, color = MaterialTheme.colorScheme.error, style = style) }
    }
}

/**
 * What there is to say about something which can be started.
 *
 * @property disabledReason why it can't be started now, or null if it can
 * @property started says that the last time has started, or null once that's plain to see
 * @property refusal why the last time was refused, or null if it wasn't or if [disabledReason] says the same
 */
internal data class StartNotes(val disabledReason: String?, val started: String?, val refusal: String?) {
    val isEmpty
        get() = disabledReason == null && started == null && refusal == null
}

/**
 * The notes on something which can be started, with why it was refused if it was.
 *
 * @param last the last time it was started, or null if it hasn't been
 * @param started says that the last time has started, or null once that's plain to see
 * @param disabledReason why it can't be started now, or null if it can
 */
internal fun startNotes(last: Start?, started: String?, disabledReason: String?): StartNotes {
    val refusal = (last?.result as? StartResult.Refused)?.reason
    return StartNotes(disabledReason, started, refusal.takeIf { it != disabledReason })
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
        // The bars' colour, which what the explanation warns of in red is legible on.
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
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
