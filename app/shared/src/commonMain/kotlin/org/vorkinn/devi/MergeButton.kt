package org.vorkinn.devi

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import org.vorkinn.devi.github.MergeAction
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequest

/**
 * Offers to merge [pr] as its [PullRequest.mergeAction] allows, and asks the user to confirm before doing so.
 *
 * @param onMerge called with the pull request's ID and the commit which was at its head when the user was asked
 */
@Composable
fun MergeButton(
    pr: PullRequest,
    onMerge: suspend (id: String, headRefOid: String) -> MergeResult,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    // The pull request as it was when the button was pressed, which the list may have moved on from since.
    var asked by remember(pr.id) { mutableStateOf<PullRequest?>(null) }
    var sending by remember(pr.id) { mutableStateOf(false) }
    var result by remember(pr.id) { mutableStateOf<MergeResult?>(null) }

    MergeControls(pr.mergeAction, sending, result, onClick = { asked = pr }, modifier)

    asked?.let { confirming ->
        ConfirmMergeDialog(
            confirming,
            onConfirm = {
                asked = null
                sending = true
                result = null
                scope.launch {
                    result = onMerge(confirming.id, confirming.headRefOid)
                    sending = false
                }
            },
            onDismiss = { asked = null },
        )
    }
}

@Composable
private fun MergeControls(
    action: MergeAction,
    sending: Boolean,
    result: MergeResult?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label =
        when {
            sending -> "Merging…"
            result == MergeResult.Merged -> "Merged"
            result == MergeResult.AutoMergeEnabled -> "Merges when green"
            else -> action.label
        }
    val disabledReason = (action as? MergeAction.Disabled)?.reason
    val done = result == MergeResult.Merged || result == MergeResult.AutoMergeEnabled
    Column(modifier) {
        Button(
            onClick,
            Modifier.fillMaxWidth(),
            enabled = !sending && !done && disabledReason == null,
            shape = MaterialTheme.shapes.medium,
        ) {
            Text(label)
        }
        if (disabledReason != null && disabledReason != label) {
            Text(
                disabledReason,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        val refusal = (result as? MergeResult.Refused)?.reason
        if (refusal != null && refusal != disabledReason) {
            Text(refusal, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ConfirmMergeDialog(pr: PullRequest, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val later =
        if (pr.mergeAction == MergeAction.MergeWhenGreen) {
            "\n\nGitHub merges it once it can, including commits pushed after this."
        } else {
            ""
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        confirmButton = { TextButton(onConfirm) { Text(pr.mergeAction.label) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
        title = { Text("${pr.mergeAction.label}?") },
        text = { Text("${pr.repo} #${pr.number}\n${pr.title}$later") },
    )
}

private val MergeAction.label
    get() = if (this == MergeAction.MergeWhenGreen) "Merge when green" else "Merge"
