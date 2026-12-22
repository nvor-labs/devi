package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun App(client: DeviClient) {
    val prsFlow = remember { client.pullRequests() }
    val prs by prsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    PullRequestList(prs)
}
