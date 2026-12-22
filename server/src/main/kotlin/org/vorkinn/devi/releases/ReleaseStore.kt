package org.vorkinn.devi.releases

import com.apollographql.apollo.exception.ApolloException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory

/**
 * The projects with release workflows. [run] reads them all every [refreshInterval], and those which [refresh] or
 * [runChanged] is told of. Only [run] writes them, one read at a time, so an older answer never replaces a newer one.
 *
 * @param coalesceDelay how long to collect changes before reading, as one release sends many events
 * @param retryInterval how long to wait before trying again to read them all for the first time
 */
class ReleaseStore(
    private val gitHub: ReleaseClient,
    private val refreshInterval: Duration = 15.minutes,
    private val coalesceDelay: Duration = 1.seconds,
    private val retryInterval: Duration = 30.seconds,
) {
    /** To read [repo] again, or everything if it's null. */
    private data class Request(val repo: String?)

    private class Known(val repository: Repository, val runs: List<Run>, val jobs: Map<Long, List<Job>>) {
        val project = repository.toProject(runs)
    }

    private val log = LoggerFactory.getLogger(ReleaseStore::class.java)
    private val queue = Channel<Request>(Channel.UNLIMITED)
    /** By their owner and name, in that order. Null until they've been read. */
    private val known = MutableStateFlow<Map<String, Known>?>(null)

    /** Has nothing until they've been read. */
    val projects: Flow<List<Project>> =
        known.filterNotNull().map { known -> known.values.map { it.project } }.distinctUntilChanged()

    /** The jobs of the projects' runs, by the runs' IDs. */
    val jobs: Flow<Map<Long, List<Job>>> =
        known
            .filterNotNull()
            .map { known -> buildMap { known.values.forEach { putAll(it.jobs) } } }
            .distinctUntilChanged()

    fun refresh(repo: String) {
        queue.trySend(Request(repo))
    }

    /** Refreshes [repo] if [workflow] is the file or the name of one of its release workflows. */
    fun runChanged(repo: String, workflow: String) {
        val workflows = known.value?.get(repo)?.repository?.workflows.orEmpty()
        if (workflows.any { it.file == workflow || it.name == workflow }) refresh(repo)
    }

    suspend fun run(): Unit = coroutineScope {
        // Catches whatever a webhook didn't: GitHub doesn't send a failed delivery again.
        launch {
            while (true) {
                queue.send(ALL)
                delay(refreshInterval)
            }
        }
        launch {
            while (true) {
                delay(retryInterval)
                if (known.value != null) break
                queue.send(ALL)
            }
        }
        for (first in queue) {
            delay(coalesceDelay)
            val requests = generateSequence(first) { queue.tryReceive().getOrNull() }.toSet()
            if (ALL in requests) readAll() else requests.forEach { read(checkNotNull(it.repo)) }
        }
    }

    private suspend fun readAll() {
        try {
            val repositories = gitHub.getRepositories().sortedBy { it.repo }
            known.value = repositories.associate { it.repo to it.withRuns() }
        } catch (e: ApolloException) {
            log.error("Couldn't read the projects, keeping what there was", e)
        }
    }

    private suspend fun read(repo: String) {
        // By itself it would look like the only project.
        val before = known.value ?: return readAll()
        try {
            val read = gitHub.getRepository(repo)?.withRuns()
            val others = before - repo
            known.value = if (read == null) others else (others + (repo to read)).toSortedMap()
        } catch (e: ApolloException) {
            log.error("Couldn't read {}, keeping what there was", repo, e)
        }
    }

    /** A failure to read the runs leaves those there were, as the versions are worth having by themselves. */
    private suspend fun Repository.withRuns(): Known {
        val runs =
            try {
                gitHub.getRuns(this)
            } catch (e: ApolloException) {
                log.error("Couldn't read the runs of {}, keeping those there were", repo, e)
                known.value?.get(repo)?.runs.orEmpty()
            }
        return Known(this, runs, jobs(runs))
    }

    /** Those of the [runs] which show. A failure to read a run's leaves those there were. */
    private suspend fun Repository.jobs(runs: List<Run>): Map<Long, List<Job>> {
        val shown = toProject(runs).runs.map { it.id }.toSet()
        val before = known.value?.get(repo)?.jobs.orEmpty()
        return buildMap {
            runs
                .filter { it.shown.id in shown }
                .forEach { run ->
                    val id = run.shown.id
                    try {
                        put(id, gitHub.getJobs(this@jobs, run))
                    } catch (e: ApolloException) {
                        log.error("Couldn't read the jobs of run {} of {}, keeping those there were", id, repo, e)
                        before[id]?.let { put(id, it) }
                    }
                }
        }
    }

    private companion object {
        val ALL = Request(null)
    }
}
