package org.vorkinn.devi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_expand
import devi.app.shared.generated.resources.ic_open
import kotlin.time.Instant
import org.jetbrains.compose.resources.painterResource
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.RunState
import org.vorkinn.devi.releases.WorkflowRun

private const val HALF_TURN = 180f

/**
 * A run, which folds out into its [jobs]. One which still needs following, or failed, starts that way.
 *
 * @param jobs none if they aren't known, in which case it opens on GitHub instead
 */
@Composable
internal fun RunRow(run: WorkflowRun, jobs: List<Job>, now: Instant, modifier: Modifier = Modifier) {
    // Only how it starts, so that it doesn't fold up under whoever watches it finish.
    var open by rememberSaveable(run.id) { mutableStateOf(run.finishedAt == null || run.state == RunState.FAILED) }
    val browser = LocalUriHandler.current
    val openOnGitHub = { browser.openUri(run.url) }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (jobs.isEmpty()) {
                Summary(run, now, Modifier.weight(1f).clickable(onClick = openOnGitHub).padding(end = 16.dp))
            } else {
                Row(
                    Modifier.weight(1f).clickable(onClickLabel = if (open) "Hide jobs" else "Show jobs") {
                        open = !open
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Summary(run, now, Modifier.weight(1f))
                    Icon(
                        painterResource(Res.drawable.ic_expand),
                        contentDescription = null,
                        Modifier.rotate(if (open) HALF_TURN else 0f),
                    )
                }
                IconButton(openOnGitHub, Modifier.padding(end = 4.dp)) {
                    Icon(painterResource(Res.drawable.ic_open), "Open ${run.name} on GitHub")
                }
            }
        }
        if (open && jobs.isNotEmpty()) {
            JobGraph(run, jobs, now, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun Summary(run: WorkflowRun, now: Instant, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RunDot(run.state)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                run.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            RunStatus(run, now)
        }
    }
}

@Composable
private fun RunStatus(run: WorkflowRun, now: Instant) {
    val state = run.state.inWords()
    when (run.state) {
        RunState.WAITING_FOR_APPROVAL,
        RunState.FAILED ->
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                AlertBadge(state, severe = run.state == RunState.FAILED)
                QuietText(run.age(now))
            }
        else -> QuietText("$state · ${run.age(now)}")
    }
}

@Composable
private fun QuietText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

/** @param state of a run or a job, or null if a job can't start yet */
@Composable
internal fun RunDot(state: RunState?) {
    when (state) {
        RunState.QUEUED,
        RunState.RUNNING -> StatusDot(WARNING_COLOR, "Under way")
        RunState.WAITING_FOR_APPROVAL -> StatusDot(WARNING_COLOR, "Needs a look")
        RunState.PASSED -> StatusDot(GOOD_COLOR, "OK")
        RunState.FAILED -> StatusDot(BAD_COLOR, "Needs a look")
        RunState.CANCELLED,
        RunState.SKIPPED -> StatusDot(NEUTRAL_COLOR, "Neither passed nor failed")
        null -> StatusDot(NEUTRAL_COLOR, "Not started")
    }
}
