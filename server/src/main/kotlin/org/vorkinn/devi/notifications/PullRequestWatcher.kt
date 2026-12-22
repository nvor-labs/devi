package org.vorkinn.devi.notifications

import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheckState
import org.vorkinn.devi.github.PullRequestMergeableState
import org.vorkinn.devi.github.PullRequestState

data class Notification(val title: String, val body: String, val url: String)

/**
 * Remembers what each pull request was like, to tell what has changed about it that's worth a notification. Nothing is
 * forgotten when a list leaves a pull request out, as GitHub's search can miss one for a moment.
 */
class PullRequestWatcher {

    /** [conflicting] and [ready] are null until GitHub has said, for one which was there at the start. */
    private data class Seen(val failed: Boolean, val conflicting: Boolean?, val ready: Boolean?)

    private val seen = mutableMapOf<String, Seen>()
    private var started = false

    /** Takes a whole list. The first one is only remembered. */
    fun list(prs: List<PullRequest>): List<Notification> {
        if (!started) {
            prs.forEach { seen[it.url] = state(it, Seen(failed = false, conflicting = null, ready = null)) }
            started = true
            return emptyList()
        }
        return prs.flatMap(::compare)
    }

    /** Takes a single pull request, which says nothing until there has been a list. */
    fun one(pr: PullRequest): List<Notification> = if (started) compare(pr) else emptyList()

    private fun compare(pr: PullRequest): List<Notification> {
        val before = seen[pr.url] ?: Seen(failed = false, conflicting = false, ready = false)
        val now = state(pr, before)
        seen[pr.url] = now
        return buildList {
            if (now.failed && !before.failed) add(notification("Checks failed", pr))
            if (now.conflicting == true && before.conflicting == false) add(notification("Merge conflict", pr))
            if (now.ready == true && before.ready == false) add(notification("Ready to merge", pr))
        }
    }

    private fun state(pr: PullRequest, before: Seen): Seen {
        val checks = pr.statusCheckRollupState
        val failed = checks == PullRequestCheckState.FAILURE || checks == PullRequestCheckState.ERROR
        // Whether it would be ready to merge, if it turns out it can be.
        val wanted =
            checks == PullRequestCheckState.SUCCESS &&
                pr.state == PullRequestState.OPEN &&
                pr.autoMergeRequestEnabledAt == null
        return when (pr.mergeableState) {
            // GitHub hasn't worked it out yet, so what was last known stands, unless something else rules it out.
            PullRequestMergeableState.UNKNOWN ->
                before.copy(failed = failed, ready = if (wanted) before.ready else false)
            PullRequestMergeableState.MERGEABLE -> Seen(failed, conflicting = false, ready = wanted)
            PullRequestMergeableState.CONFLICTING -> Seen(failed, conflicting = true, ready = false)
        }
    }

    private fun notification(title: String, pr: PullRequest): Notification {
        val repository = pr.url.substringBefore("/pull/").substringAfterLast('/')
        return Notification(title, "$repository#${pr.number}: ${pr.title}", pr.url)
    }
}
