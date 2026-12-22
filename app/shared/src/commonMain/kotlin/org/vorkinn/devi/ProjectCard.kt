package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
    Column(modifier.fillMaxWidth()) {
        Header(project, now)
        project.runs.forEach { run ->
            key(run.id) {
                RowDivider()
                RunRow(run, jobs[run.id].orEmpty(), now)
            }
        }
        if (project.release != null || project.promotion != null) {
            RowDivider()
            StartFooter(project, now, starts)
        }
        RowDivider()
    }
}

@Composable
private fun Header(project: Project, now: Instant, modifier: Modifier = Modifier) {
    Column(
        modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(project.name, style = MaterialTheme.typography.titleMedium)
        Versions(project, now)
    }
}

@Composable
private fun Versions(project: Project, now: Instant) {
    if (project.latest == null && project.production == null) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        project.latest?.let { Badge("Latest ${it.tag} · ${it.publishedAt.age(now)}") }
        project.production?.let { Badge("Production $it", accent = true) }
    }
}

/** The buttons side by side, with what there is to say about either below them, where it has the whole width. */
@Composable
private fun StartFooter(project: Project, now: Instant, starts: Starts, modifier: Modifier = Modifier) {
    val release = project.release
    val promotion = project.promotion
    Column(modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            release?.let {
                ReleaseButton(project, it, starts, Modifier.weight(1f), showNotes = false, tonal = promotion != null)
            }
            promotion?.let { PromoteButton(project, it, now, starts, Modifier.weight(1f), showNotes = false) }
        }
        release?.let { StartNotesText(releaseNotes(project, it, starts)) }
        promotion?.let { StartNotesText(promotionNotes(project, it, starts)) }
    }
}
