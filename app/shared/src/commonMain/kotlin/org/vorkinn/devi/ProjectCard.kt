package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Instant
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.Project

/** What to call the project, which is its repository without the owner. */
internal val Project.name
    get() = repo.substringAfterLast('/')

/** @param jobs of the runs, by their IDs, as far as they're known */
@Composable
fun ProjectCard(
    project: Project,
    jobs: Map<Long, List<Job>>,
    now: Instant,
    starts: Starts,
    modifier: Modifier = Modifier,
) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(project.name, style = MaterialTheme.typography.titleMedium)
                Versions(project, now)
            }
            Column {
                project.runs.forEach { run -> key(run.id) { RunRow(run, jobs[run.id].orEmpty(), now) } }
            }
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
private fun StartButtons(project: Project, now: Instant, starts: Starts, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        project.release?.let { ReleaseButton(project, it, starts, Modifier.weight(1f)) }
        project.promotion?.let { PromoteButton(project, it, now, starts, Modifier.weight(1f)) }
    }
}
