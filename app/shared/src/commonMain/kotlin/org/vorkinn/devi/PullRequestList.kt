package org.vorkinn.devi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.vorkinn.devi.github.PullRequest

/** @param onOpen told the ID of the pull request that was tapped */
@Composable
fun PullRequestList(prs: List<PullRequest>, modifier: Modifier = Modifier, onOpen: (id: String) -> Unit = {}) {
    LazyColumn(modifier.safeDrawingPadding()) {
        items(prs) { pr -> Text(pr.title, Modifier.clickable { onOpen(pr.id) }) }
    }
}
