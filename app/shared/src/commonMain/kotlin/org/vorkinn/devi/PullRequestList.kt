package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.vorkinn.devi.github.PullRequest

/** @param onOpen told the ID of the pull request that was tapped */
@Composable
fun PullRequestList(prs: List<PullRequest>, modifier: Modifier = Modifier, onOpen: (id: String) -> Unit = {}) {
    val newestFirst = remember(prs) { prs.sortedByDescending { it.updatedAt } }
    val state = rememberLazyListState()
    // A keyed list keeps its first card in place, which would hide one that moved above it. At the top, stay there.
    // Before the first layout, as when coming back from a pull request, the saved position has yet to be applied.
    SideEffect { if (state.layoutInfo.totalItemsCount > 0 && !state.canScrollBackward) state.requestScrollToItem(0) }
    LazyColumn(
        modifier.safeDrawingPadding(),
        state,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(newestFirst, key = { it.id }) { pr -> PullRequestCard(pr, onClick = { onOpen(pr.id) }) }
    }
}
