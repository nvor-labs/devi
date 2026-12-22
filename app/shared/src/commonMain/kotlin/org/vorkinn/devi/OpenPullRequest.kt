package org.vorkinn.devi

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheckStatus
import org.vorkinn.devi.github.PullRequestDetail

private val POLL_INTERVAL = 10.seconds

/**
 * The screen of the pull request [id], fetched when it opens, whenever [listEntry] changes, and every 10 seconds while
 * a check is running. Nothing is fetched while the screen isn't showing.
 *
 * @param listEntry the pull request as the list has it, or null if the list hasn't arrived
 */
@Composable
@Suppress("TooGenericExceptionCaught") // Whatever fails, the screen has to say so.
fun OpenPullRequest(
    id: String,
    listEntry: PullRequest?,
    fetch: suspend (id: String) -> PullRequestDetail,
    onMerge: suspend (id: String, headRefOid: String) -> MergeResult,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var detail by remember(id) { mutableStateOf<PullRequestDetail?>(null) }
    var failed by remember(id) { mutableStateOf(false) }
    var retries by remember(id) { mutableIntStateOf(0) }
    val currentFetch by rememberUpdatedState(fetch)
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(id, listEntry, retries, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                try {
                    detail = currentFetch(id)
                    failed = false
                } catch (e: Exception) {
                    // A lost connection and a timeout arrive as CancellationExceptions, so only stop if the screen has.
                    currentCoroutineContext().ensureActive()
                    println("Couldn't fetch the pull request: $e")
                    failed = true
                }
                // A check which finishes may not change the list entry, as long as others are running.
                val running = detail?.checks.orEmpty().any { it.status == PullRequestCheckStatus.PENDING }
                if (running) delay(POLL_INTERVAL)
            } while (running)
        }
    }

    val pullRequest = detail?.pullRequest ?: listEntry
    PullRequestDetailScreen(
        pullRequest = pullRequest,
        detail = detail,
        failed = failed,
        onBack = onBack,
        modifier = modifier,
        onRetry = {
            failed = false
            retries++
        },
    ) {
        pullRequest?.let { MergeButton(it, onMerge, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
    }
}
