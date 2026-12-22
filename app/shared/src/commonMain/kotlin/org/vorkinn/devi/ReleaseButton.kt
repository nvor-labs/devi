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

/**
 * Offers to release [project] as its [action] allows, and asks the user which version it is before doing so.
 *
 * @param showNotes false where the [releaseNotes] are shown elsewhere
 * @param tonal for where the button beside it matters more
 */
@Composable
fun ReleaseButton(
    project: Project,
    action: ReleaseAction,
    starts: Starts,
    modifier: Modifier = Modifier,
    showNotes: Boolean = true,
    tonal: Boolean = false,
) {
    // What there was to release when the button was pressed, which the list may have moved on from since.
    var asked by remember(project.repo) { mutableStateOf<ReleaseAction.Available?>(null) }

    StartButton(
        "Release",
        sending = starts.lastRelease(project)?.sending == true,
        notes = releaseNotes(project, action, starts),
        onClick = { asked = action as? ReleaseAction.Available },
        modifier,
        showNotes = showNotes,
        tonal = tonal,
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

/** What there is to say about releasing [project], which [ReleaseButton] shows unless it's told not to. */
internal fun releaseNotes(project: Project, action: ReleaseAction, starts: Starts): StartNotes {
    val last = starts.lastRelease(project)
    return startNotes(
        last,
        started = last?.takeIf { it.awaitsRun(project.runs) }?.let { "Started releasing ${it.tag}" },
        disabledReason = (action as? ReleaseAction.Disabled)?.reason,
    )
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
