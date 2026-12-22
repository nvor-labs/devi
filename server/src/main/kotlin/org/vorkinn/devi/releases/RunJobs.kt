package org.vorkinn.devi.releases

import com.apollographql.apollo.exception.ApolloHttpException
import java.net.HttpURLConnection
import java.util.Collections
import kotlin.io.encoding.Base64
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import org.vorkinn.devi.github.GitHubRestClient

/** How many files and runs are remembered. */
private const val MAX_REMEMBERED = 200

/** The usual one. */
private const val LOAD_FACTOR = 0.75f

/** No release has more jobs, and those beyond are left out. */
private const val MAX_JOBS = 100

/** Reads the jobs of runs. What can't change any more is read only once. */
class RunJobs(private val rest: GitHubRestClient) {
    /** The jobs in a workflow's file as of a commit. */
    private val files = remembered<String, List<WorkflowJob>>()
    /** By the run and when it finished, as one can be run again. */
    private val finished = remembered<Pair<Long, Instant>, List<Job>>()

    suspend fun of(repo: String, run: Run): List<Job> {
        val key = run.shown.finishedAt?.let { run.shown.id to it }
        finished[key]?.let {
            return it
        }
        val listed = rest.get<GitHubJobs>("/repos/$repo/actions/runs/${run.shown.id}/jobs?per_page=$MAX_JOBS").jobs
        return jobGraph(run, listed, workflows(repo, run)).also { if (key != null) finished[key] = it }
    }

    /** The run's own workflow and all which it calls, by their files' names. */
    private suspend fun workflows(repo: String, run: Run): Map<String, List<WorkflowJob>> {
        val read = mutableMapOf<String, List<WorkflowJob>>()
        val toRead = ArrayDeque(listOf(run.file))
        while (toRead.isNotEmpty()) {
            val file = toRead.removeFirst()
            if (file in read) continue
            val jobs = jobs(repo, file, run.commit)
            read[file] = jobs
            toRead += jobs.mapNotNull { job -> job.uses?.let(::calledFile) }
        }
        return read
    }

    private suspend fun jobs(repo: String, file: String, commit: String): List<WorkflowJob> {
        val path = "/repos/$repo/contents/.github/workflows/$file?ref=$commit"
        return files[path]
            ?: try {
                    parseWorkflowJobs(rest.get<GitHubFile>(path).text)
                } catch (e: ApolloHttpException) {
                    if (e.statusCode == HttpURLConnection.HTTP_NOT_FOUND) emptyList() else throw e
                }
                .also { files[path] = it }
    }

    /** The one which hasn't been used for the longest makes room for the next. */
    private fun <K, V> remembered(): MutableMap<K, V> =
        Collections.synchronizedMap(
            object : LinkedHashMap<K, V>(MAX_REMEMBERED, LOAD_FACTOR, /* accessOrder= */ true) {
                override fun removeEldestEntry(eldest: Map.Entry<K, V>) = size > MAX_REMEMBERED
            }
        )
}

@Serializable private class GitHubJobs(val jobs: List<GitHubJob>)

@Serializable
private class GitHubFile(private val content: String) {
    /** GitHub breaks it into lines. */
    val text
        get() = Base64.Mime.decode(content).decodeToString()
}
