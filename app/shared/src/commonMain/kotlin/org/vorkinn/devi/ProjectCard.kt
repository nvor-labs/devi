package org.vorkinn.devi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.RunState
import org.vorkinn.devi.releases.WorkflowRun

/** What to call the project, which is its repository without the owner. */
internal val Project.name
    get() = repo.substringAfterLast('/')

@Composable
fun ProjectCard(project: Project, now: Instant, starts: Starts, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(project.name, style = MaterialTheme.typography.titleMedium)
                Versions(project, now)
            }
            Column { project.runs.forEach { RunRow(it, now) } }
            if (project.release != null || project.promotion != null) {
                StartButtons(project, now, starts, Modifier.padding(horizontal = 16.dp))
            }
        }
    }
}

@Composable
private fun Versions(project: Project, now: Instant) {
    if (project.latest == null && project.production == null) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        project.latest?.let { Badge("Latest ${it.tag} · ${it.publishedAt.age(now)}") }
        project.production?.let { Badge("Production $it") }
    }
}

@Composable
private fun RunRow(run: WorkflowRun, now: Instant, modifier: Modifier = Modifier) {
    val browser = LocalUriHandler.current
    Row(
        modifier
            .fillMaxWidth()
            .clickable { browser.openUri(run.url) }
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 6.dp),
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

@Composable
private fun RunDot(state: RunState) {
    when (state) {
        RunState.QUEUED,
        RunState.RUNNING -> StatusDot(WARNING_COLOR, "Under way")
        RunState.WAITING_FOR_APPROVAL -> StatusDot(WARNING_COLOR, "Needs a look")
        RunState.PASSED -> StatusDot(GOOD_COLOR, "OK")
        RunState.FAILED -> StatusDot(BAD_COLOR, "Needs a look")
        RunState.CANCELLED,
        RunState.SKIPPED -> StatusDot(NEUTRAL_COLOR, "Neither passed nor failed")
    }
}

@Composable
private fun StartButtons(project: Project, now: Instant, starts: Starts, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        project.release?.let { ReleaseButton(project, it, starts, Modifier.weight(1f)) }
        project.promotion?.let { PromoteButton(project, it, now, starts, Modifier.weight(1f)) }
    }
}
