package org.vorkinn.devi

import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.vorkinn.devi.github.PullRequest

@Composable
fun App(client: DeviClient) {
    val prsFlow = remember { client.pullRequests() }
    val prs by prsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    PullRequestList(prs)
}

@Composable
fun PullRequestList(prs: List<PullRequest>, modifier: Modifier = Modifier) {
    LazyColumn(modifier.safeDrawingPadding()) {
        items(prs) { pr -> Text(pr.title) }
    }
}
