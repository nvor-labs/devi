package org.vorkinn.devi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.Project

/**
 * The projects with release workflows. Those with something to start come first, which doesn't depend on their runs, so
 * that a project stays where it is while they go on.
 *
 * @param projects null until the first list arrives
 * @param jobs of the projects' runs, by their IDs, as far as they're known
 */
@Composable
fun ReleaseList(
    projects: List<Project>?,
    jobs: Map<Long, List<Job>>,
    starts: Starts,
    modifier: Modifier = Modifier,
    clock: Clock = Clock.System,
) {
    val shown =
        remember(projects) {
            projects?.sortedWith(
                compareBy({ it.release == null && it.promotion == null }, { it.name.lowercase() }, { it.repo })
            )
        }
    Box(modifier.fillMaxSize().safeDrawingPadding()) {
        when {
            shown == null -> CenteredLoading()
            shown.isEmpty() -> NoProjects()
            else -> Projects(shown, jobs, starts, clock)
        }
    }
}

@Composable
private fun Projects(
    projects: List<Project>,
    jobs: Map<Long, List<Job>>,
    starts: Starts,
    clock: Clock,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow(clock)
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(projects, key = { _, project -> project.repo }) { index, project ->
            // The band is a part of the project's item, so that every item is still keyed by its project.
            Column {
                if (index > 0) ProjectGap()
                ProjectCard(project, jobs, now, starts)
            }
        }
    }
}

/** A recessed band, which sets a project apart from the one above it. */
@Composable
private fun ProjectGap(modifier: Modifier = Modifier) {
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(10.dp).background(MaterialTheme.colorScheme.surfaceContainerLow))
        RowDivider()
    }
}

@Composable
private fun NoProjects(modifier: Modifier = Modifier) {
    EmptyNote(
        "No projects here yet",
        "A repository shows up here once it has a workflow which releases, promotes or deploys it.",
        modifier,
    )
}
