package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.Project

/**
 * The projects with release workflows. Those with something to start come first, which doesn't depend on their runs, so
 * that a card stays where it is while they go on.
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
            shown == null ->
                CircularProgressIndicator(Modifier.padding(16.dp).semantics { contentDescription = "Loading" })
            shown.isEmpty() -> NoProjects(Modifier.padding(16.dp))
            else -> Cards(shown, jobs, starts, clock)
        }
    }
}

@Composable
private fun Cards(
    projects: List<Project>,
    jobs: Map<Long, List<Job>>,
    starts: Starts,
    clock: Clock,
    modifier: Modifier = Modifier,
) {
    val now by rememberNow(clock)
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(projects, key = { it.repo }) { ProjectCard(it, jobs, now, starts) }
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
