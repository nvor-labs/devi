package org.vorkinn.devi.releases

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.exception.ApolloGraphQLException
import com.apollographql.apollo.exception.ApolloHttpException
import io.ktor.http.encodeURLPathPart
import java.net.HttpURLConnection
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.vorkinn.devi.github.GitHubRestClient
import org.vorkinn.devi.github.graphql.GetProjectQuery
import org.vorkinn.devi.github.graphql.GetProjectsQuery
import org.vorkinn.devi.github.graphql.fragment.ProjectFields

private const val ORGANIZATION = "nvor-labs"

/** How many of a workflow's latest runs are looked at. An older one which still hasn't finished is left out. */
private const val RECENT_RUNS = 5

/**
 * Reads and starts releases on GitHub. Everything here throws an [com.apollographql.apollo.exception.ApolloException]
 * if it fails, and sends a write only once.
 */
class ReleaseClient(private val apolloClient: ApolloClient, private val rest: GitHubRestClient) {

    private val runJobs = RunJobs(rest)

    /** The organization's repositories which have release workflows. */
    suspend fun getRepositories(): List<Repository> {
        val response = apolloClient.query(GetProjectsQuery(ORGANIZATION)).execute()
        response.throwErrors()
        return response.data?.organization?.repositories?.nodes.orEmpty().mapNotNull {
            it?.projectFields?.toRepository()
        }
    }

    /** Null if [repo] has no release workflows, or if the organization has no such repository. */
    suspend fun getRepository(repo: String): Repository? {
        if (!repo.startsWith("$ORGANIZATION/")) return null
        val query = GetProjectQuery(ORGANIZATION, repo.removePrefix("$ORGANIZATION/"))
        val response = apolloClient.query(query).execute()
        response.throwErrors(except = "NOT_FOUND")
        return response.data?.repository?.projectFields?.toRepository()
    }

    /** The latest runs of the release workflows, and the last promotion which passed if that's an older one. */
    suspend fun getRuns(repository: Repository): List<Run> =
        repository.workflows.flatMap { workflow ->
            val recent = getRuns(repository, workflow, "per_page=$RECENT_RUNS")
            val passed =
                if (workflow != repository.promoteWorkflow?.file || recent.any { it.isPassed }) emptyList()
                else getRuns(repository, workflow, "per_page=1&status=success")
            (recent + passed).map { it.toRun(repository, workflow) }
        }

    /** The jobs of a [run] of one of the [repository]'s workflows, in the order they can start in. */
    suspend fun getJobs(repository: Repository, run: Run): List<Job> = runJobs.of(repository.repo, run)

    /** Publishes a release of [commit], for which GitHub makes the [tag] and writes the notes. */
    suspend fun publishRelease(repo: String, tag: String, commit: String, beta: Boolean) {
        val release = buildJsonObject {
            put("tag_name", tag)
            put("target_commitish", commit)
            put("generate_release_notes", true)
            if (beta) {
                put("prerelease", true)
                // The latest is always a stable one.
                put("make_latest", "false")
            }
        }
        rest.post("/repos/$repo/releases", release)
    }

    suspend fun startPromotion(repository: Repository, workflow: PromoteWorkflow, tag: String) {
        val run = buildJsonObject {
            put("ref", repository.branch)
            putJsonObject("inputs") { put(workflow.input, tag) }
        }
        rest.post("${path(repository, workflow.file)}/dispatches", run)
    }

    private suspend fun getRuns(repository: Repository, workflow: WorkflowFile, query: String): List<GitHubRun> =
        try {
            rest.get<GitHubRuns>("${path(repository, workflow)}/runs?$query").runs
        } catch (e: ApolloHttpException) {
            // GitHub doesn't know a workflow yet which it has never had a reason to run.
            if (e.statusCode == HttpURLConnection.HTTP_NOT_FOUND) emptyList() else throw e
        }

    private suspend fun GitHubRun.toRun(repository: Repository, workflow: WorkflowFile): Run {
        val tag = branch?.takeIf { event != "workflow_dispatch" && it in repository.tags }
        return Run(
            file = workflow.file,
            tag = tag,
            commit = commit,
            shown =
                WorkflowRun(
                    id = id,
                    workflow = workflow.name,
                    // GitHub's title for a run which a tag started is the commit's, which doesn't say the version.
                    title = tag ?: title ?: workflow.name,
                    url = url,
                    state = if (isFinished) endState else unfinishedState(repository, this),
                    startedAt = startedAt ?: createdAt,
                    finishedAt = updatedAt.takeIf { isFinished },
                ),
        )
    }

    private suspend fun unfinishedState(repository: Repository, run: GitHubRun): RunState {
        // One job can wait for approval while others run, and it's the approval which needs someone. GitHub also calls
        // a run waiting which has yet to get a runner, so its status alone doesn't say.
        val pending = rest.get<List<JsonObject>>("/repos/${repository.repo}/actions/runs/${run.id}/pending_deployments")
        return when {
            pending.isNotEmpty() -> RunState.WAITING_FOR_APPROVAL
            run.status == "in_progress" -> RunState.RUNNING
            else -> RunState.QUEUED
        }
    }

    private fun path(repository: Repository, workflow: WorkflowFile) =
        "/repos/${repository.repo}/actions/workflows/${workflow.file.encodeURLPathPart()}"
}

@Serializable private class GitHubRuns(@SerialName("workflow_runs") val runs: List<GitHubRun>)

@Serializable
private class GitHubRun(
    val id: Long,
    @SerialName("display_title") val title: String? = null,
    /** What it ran on, which can be a tag too. */
    @SerialName("head_branch") val branch: String? = null,
    @SerialName("head_sha") val commit: String,
    val event: String? = null,
    @SerialName("html_url") val url: String,
    val status: String? = null,
    val conclusion: String? = null,
    @SerialName("created_at") val createdAt: Instant,
    /** When it was last started, as a run can be again. */
    @SerialName("run_started_at") val startedAt: Instant? = null,
    @SerialName("updated_at") val updatedAt: Instant,
) {
    val isFinished
        get() = status == "completed"

    val isPassed
        get() = isFinished && endState == RunState.PASSED

    val endState
        get() = endState(conclusion)
}

/** What GitHub's [conclusion] of a run or a job comes to. */
internal fun endState(conclusion: String?) =
    when (conclusion) {
        "success",
        "neutral" -> RunState.PASSED
        "cancelled" -> RunState.CANCELLED
        "skipped" -> RunState.SKIPPED
        // Such as failure, timed_out and startup_failure.
        else -> RunState.FAILED
    }

private fun <D : Operation.Data> ApolloResponse<D>.throwErrors(except: String? = null) {
    exception?.let { throw it }
    val errors = errors.orEmpty().filterNot { except != null && it.nonStandardFields?.get("type") == except }
    if (errors.isNotEmpty()) throw ApolloGraphQLException(errors)
}

/** Null if it has no release workflows. */
private fun ProjectFields.toRepository(): Repository? {
    val head = defaultBranchRef?.target?.onCommit
    val releaseWorkflows =
        workflows
            ?.onTree
            ?.entries
            .orEmpty()
            .mapNotNull { entry -> entry.`object`?.onBlob?.text?.let { parseWorkflowFile(entry.name, it) } }
            .releaseWorkflows()
    if (head == null || releaseWorkflows.isEmpty()) return null
    return Repository(
        repo = nameWithOwner,
        url = url,
        branch = defaultBranchRef.name,
        commit = head.oid,
        commitTitle = head.messageHeadline,
        workflows = releaseWorkflows,
        tags =
            tags?.nodes.orEmpty().filterNotNull().associate {
                it.name to it.target?.run { onTag?.target?.oid ?: oid }.orEmpty()
            },
        releases =
            releases.nodes.orEmpty().filterNotNull().mapNotNull { release ->
                release.publishedAt?.takeUnless { release.isDraft }?.let { Release(release.tagName, release.url, it) }
            },
    )
}
