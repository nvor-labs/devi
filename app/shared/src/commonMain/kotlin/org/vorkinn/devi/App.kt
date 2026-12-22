package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.async
import org.vorkinn.devi.github.PullRequest

@Composable
fun App(client: DeviClient) {
    val prsFlow = remember { client.pullRequests() }
    // Null until the first list arrives.
    val prs by prsFlow.collectAsStateWithLifecycle<List<PullRequest>?>(initialValue = null)
    var openPrId by rememberSaveable { mutableStateOf<String?>(null) }
    // Keeps the list's scroll position while a pull request is open.
    val screens = rememberSaveableStateHolder()
    // Leaving a pull request's screen mustn't cancel a merge the user has confirmed, so merges run here.
    val merges = rememberCoroutineScope()

    // A pull request which has been merged or closed leaves the list.
    LaunchedEffect(prs, openPrId) {
        if (prs?.none { it.id == openPrId } == true) openPrId = null
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = openPrId != null,
        onBackCompleted = { openPrId = null },
    )

    val id = openPrId
    if (id == null) {
        screens.SaveableStateProvider("list") { PullRequestList(prs.orEmpty(), onOpen = { openPrId = it }) }
    } else {
        OpenPullRequest(
            id,
            listEntry = prs?.find { it.id == id },
            fetch = client::pullRequestDetail,
            onMerge = { prId, headRefOid -> merges.async { client.merge(prId, headRefOid) }.await() },
            onBack = { openPrId = null },
        )
    }
}
