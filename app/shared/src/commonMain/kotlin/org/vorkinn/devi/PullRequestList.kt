package org.vorkinn.devi

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.vorkinn.devi.github.PullRequest

/**
 * @param prs null until the first list arrives
 * @param onOpen told the ID of the pull request that was tapped
 */
@Composable
fun PullRequestList(prs: List<PullRequest>?, modifier: Modifier = Modifier, onOpen: (id: String) -> Unit = {}) {
    Box(modifier.fillMaxSize().safeDrawingPadding()) {
        when {
            prs == null -> CenteredLoading()
            prs.isEmpty() ->
                EmptyNote("No open pull requests", "Open pull requests across your repositories show up here.")
            else -> PullRequestCards(prs, onOpen)
        }
    }
}

@Composable
private fun PullRequestCards(prs: List<PullRequest>, onOpen: (id: String) -> Unit, modifier: Modifier = Modifier) {
    val newestFirst = remember(prs) { prs.sortedByDescending { it.updatedAt } }
    LazyColumn(modifier, rememberListStateAtTop(), contentPadding = PaddingValues(bottom = 16.dp)) {
        items(newestFirst, key = { it.id }) { pr -> PullRequestCard(pr, onClick = { onOpen(pr.id) }) }
    }
}
