package org.vorkinn.devi

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.ReleaseAction
import org.vorkinn.devi.releases.VersionBump

private const val SHORT_COMMIT_LENGTH = 7

/** Offers to release [project] as its [action] allows, and asks the user which version it is before doing so. */
@Composable
fun ReleaseButton(project: Project, action: ReleaseAction, starts: Starts, modifier: Modifier = Modifier) {
    // What there was to release when the button was pressed, which the list may have moved on from since.
    var asked by remember(project.repo) { mutableStateOf<ReleaseAction.Available?>(null) }
    val last = starts.lastRelease(project)

    StartButton(
        "Release",
        last,
        started = last?.takeIf { it.awaitsRun(project.runs) }?.let { "Started releasing ${it.tag}" },
        disabledReason = (action as? ReleaseAction.Disabled)?.reason,
        onClick = { asked = action as? ReleaseAction.Available },
        modifier,
    )

    asked?.let { confirming ->
        ConfirmReleaseDialog(
            project.repo,
            confirming,
            onConfirm = { tag ->
                asked = null
                starts.release(project, tag, confirming.commit)
            },
            onDismiss = { asked = null },
        )
    }
}

@Composable
private fun ConfirmReleaseDialog(
    repo: String,
    action: ReleaseAction.Available,
    onConfirm: (tag: String) -> Unit,
    onDismiss: () -> Unit,
) {
    StartDialog(
        "Release",
        options = action.next.sortedBy { it.bump }.map { VersionOption(it.tag, it.bump.inWords()) },
        preselected = action.next.first { it.bump == VersionBump.MINOR }.tag,
        onConfirm,
        onDismiss,
    ) {
        Text(repo)
        Text("${action.commitTitle} (${action.commit.take(SHORT_COMMIT_LENGTH)})")
    }
}

private fun VersionBump.inWords() =
    when (this) {
        VersionBump.PATCH -> "Patch"
        VersionBump.MINOR -> "Minor"
        VersionBump.MAJOR -> "Major"
    }
