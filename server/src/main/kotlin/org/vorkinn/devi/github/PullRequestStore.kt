package org.vorkinn.devi.github

import com.apollographql.apollo.exception.ApolloException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import org.vorkinn.devi.notifications.Notification
import org.vorkinn.devi.notifications.PullRequestWatcher

private const val MAX_RETRIES = 3

/**
 * The open pull requests. [run] fetches them all every [refreshInterval], and whatever [refresh] is told has changed.
 * Only [run] writes the list, one fetch at a time, so an older answer never replaces a newer one.
 *
 * @param coalesceDelay how long to collect changes before fetching, as one CI run sends many events
 * @param retryDelay how long to wait for GitHub to work out whether a pull request can be merged
 * @param notify told of each change to a pull request which is worth a notification
 * @param alerted the URLs of the pull requests which have a notification
 * @param closed told of each single pull request it fetched which is merged, closed or no longer there
 */
class PullRequestStore(
    private val gitHub: GitHubClient,
    private val refreshInterval: Duration = 15.minutes,
    private val coalesceDelay: Duration = 1.seconds,
    private val retryDelay: Duration = 10.seconds,
    private val notify: (Notification) -> Unit = {},
    private val alerted: () -> Collection<String> = { emptyList() },
    private val closed: (Change.One) -> Unit = {},
) {
    private class Request(val change: Change, val retries: Int = 0)

    private val log = LoggerFactory.getLogger(PullRequestStore::class.java)
    private val queue = Channel<Request>(Channel.UNLIMITED)
    private val prs = MutableStateFlow<List<PullRequest>>(emptyList())
    private val watcher = PullRequestWatcher()

    val pullRequests: StateFlow<List<PullRequest>> = prs.asStateFlow()

    fun refresh(change: Change) {
        queue.trySend(Request(change))
    }

    suspend fun run(): Unit = coroutineScope {
        // Catches whatever a webhook didn't: GitHub doesn't send a failed delivery again.
        launch {
            while (true) {
                refresh(Change.All)
                delay(refreshInterval)
            }
        }
        for (first in queue) {
            delay(coalesceDelay)
            val requests = generateSequence(first) { queue.tryReceive().getOrNull() }.toList()
            // Each change once, the whole list first: a single pull request's own answer is newer than the search's.
            requests
                .groupBy { it.change }
                .mapValues { (_, same) -> same.minOf { it.retries } }
                .entries
                .sortedBy { it.key != Change.All }
                .forEach { (change, retries) ->
                    // GitHub works this out only when asked, and sends no event once it has.
                    if (fetch(change) && retries < MAX_RETRIES) {
                        launch {
                            delay(retryDelay)
                            queue.send(Request(change, retries + 1))
                        }
                    }
                }
        }
    }

    /** Returns whether GitHub hasn't yet worked out if each open pull request it fetched can be merged. */
    private suspend fun fetch(change: Change): Boolean {
        val fetched =
            try {
                when (change) {
                    Change.All ->
                        gitHub
                            .getOpenPullRequests()
                            .filter { it.isOpen }
                            .also {
                                prs.value = it
                                watcher.list(it).forEach(notify)
                                lookUpAlerted(it)
                            }
                    is Change.One -> listOfNotNull(update(change)).onEach { watcher.one(it).forEach(notify) }
                }
            } catch (e: ApolloException) {
                log.error("Couldn't fetch {}, keeping what there was", change, e)
                return false
            }
        return fetched.any {
            it.mergeableState == PullRequestMergeableState.UNKNOWN ||
                it.mergeStateStatus == PullRequestMergeStateStatus.UNKNOWN
        }
    }

    /**
     * Has each pull request fetched which has a notification without being among the [open] ones. It may have been
     * merged without a webhook saying so, but the search can also miss an open one for a moment.
     */
    private fun lookUpAlerted(open: List<PullRequest>) {
        alerted()
            .mapNotNull { Change.One.of(it) }
            .distinct()
            .filter { change -> open.none { change.isAt(it.url) } }
            .forEach(::refresh)
    }

    /**
     * Puts the pull request in the list, or takes it out and tells [closed] if it's no longer open. Returns it if it's
     * open.
     */
    private suspend fun update(change: Change.One): PullRequest? {
        val pr = gitHub.getPullRequest(change.owner, change.repo, change.number)?.takeIf { it.isOpen }
        if (pr == null) closed(change)
        val path = "/${change.owner}/${change.repo}/pull/${change.number}"
        val list = prs.value
        val index = list.indexOfFirst { it.url.endsWith(path, ignoreCase = true) }
        prs.value =
            when {
                pr == null -> list.filterIndexed { i, _ -> i != index }
                index < 0 -> listOf(pr) + list
                else -> list.toMutableList().apply { set(index, pr) }
            }
        return pr
    }

    private val PullRequest.isOpen
        get() = state == PullRequestState.OPEN || state == PullRequestState.DRAFT
}
