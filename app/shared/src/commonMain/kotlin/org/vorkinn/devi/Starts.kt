package org.vorkinn.devi

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.StartResult
import org.vorkinn.devi.releases.WorkflowRun

/**
 * The last release and the last promotion the user confirmed of each project. They're kept here because a card forgets
 * what it knew once it scrolls away or another tab shows, and would offer again what is still being sent.
 *
 * @param scope what the answers are waited for in, which has to outlive the cards
 */
@Stable
class Starts(
    private val scope: CoroutineScope,
    private val release: suspend (repo: String, tag: String, commit: String) -> StartResult,
    private val promote: suspend (repo: String, tag: String) -> StartResult,
) {
    private val releases = mutableStateMapOf<String, Start>()
    private val promotions = mutableStateMapOf<String, Start>()

    internal fun lastRelease(project: Project): Start? = releases[project.repo]

    internal fun lastPromotion(project: Project): Start? = promotions[project.repo]

    internal fun release(project: Project, tag: String, commit: String) =
        start(releases, project, tag) { release(project.repo, tag, commit) }

    internal fun promote(project: Project, tag: String) = start(promotions, project, tag) { promote(project.repo, tag) }

    private fun start(last: MutableMap<String, Start>, project: Project, tag: String, ask: suspend () -> StartResult) {
        // A second tap can come before the dialog has gone.
        if (last[project.repo]?.sending == true) return
        val start = Start(tag, project.runs.map { it.id }.toSet())
        last[project.repo] = start
        scope.launch { last[project.repo] = start.copy(result = ask()) }
    }
}

/**
 * A release or a promotion of [tag] which the user confirmed.
 *
 * @property runsBefore the IDs of the runs there were by then
 * @property result null until there's an answer
 */
internal data class Start(val tag: String, val runsBefore: Set<Long>, val result: StartResult? = null) {
    val sending
        get() = result == null

    /** Whether it has started without any of [runs] being its own. */
    fun awaitsRun(runs: List<WorkflowRun>) = result == StartResult.Started && runs.all { it.id in runsBefore }
}
