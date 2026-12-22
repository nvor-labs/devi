package org.vorkinn.devi.github

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.Mutation
import com.apollographql.apollo.exception.ApolloGraphQLException
import org.vorkinn.devi.github.graphql.EnablePullRequestAutoMergeMutation
import org.vorkinn.devi.github.graphql.GetOpenPullRequestsQuery
import org.vorkinn.devi.github.graphql.GetPullRequestDetailQuery
import org.vorkinn.devi.github.graphql.GetPullRequestQuery
import org.vorkinn.devi.github.graphql.GetPullRequestToMergeQuery
import org.vorkinn.devi.github.graphql.MergePullRequestMutation
import org.vorkinn.devi.github.graphql.fragment.PullRequestFields
import org.vorkinn.devi.github.graphql.type.CheckConclusionState
import org.vorkinn.devi.github.graphql.type.CheckStatusState
import org.vorkinn.devi.github.graphql.type.MergeStateStatus
import org.vorkinn.devi.github.graphql.type.MergeableState
import org.vorkinn.devi.github.graphql.type.PullRequestMergeMethod
import org.vorkinn.devi.github.graphql.type.PullRequestState as ApolloPullRequestState
import org.vorkinn.devi.github.graphql.type.StatusState

/**
 * Signs in as the GitHub App in GITHUB_APP_CLIENT_ID and GITHUB_APP_PRIVATE_KEY_BASE64. Without them, as when running
 * locally, it uses the personal token in GITHUB_TOKEN.
 */
fun gitHubApolloClient(env: Map<String, String>): ApolloClient {
    val clientId = env["GITHUB_APP_CLIENT_ID"] ?: return gitHubApolloClient(env["GITHUB_TOKEN"])
    val privateKey = requireNotNull(env["GITHUB_APP_PRIVATE_KEY_BASE64"]) { "GITHUB_APP_PRIVATE_KEY_BASE64 isn't set" }
    return gitHubApolloClient(GitHubAppAuth(clientId, privateKey))
}

/** GitHub answers every GraphQL request without a [token] with a 401. */
fun gitHubApolloClient(token: String?, serverUrl: String = "https://api.github.com/graphql"): ApolloClient =
    ApolloClient.Builder()
        .serverUrl(serverUrl)
        .apply { if (!token.isNullOrBlank()) addHttpHeader("Authorization", "Bearer $token") }
        .build()

fun gitHubApolloClient(auth: GitHubAppAuth, serverUrl: String = "https://api.github.com/graphql"): ApolloClient =
    ApolloClient.Builder().serverUrl(serverUrl).addHttpInterceptor(auth).build()

/** @param method how to merge it, or null if its repository allows no way of merging */
class PullRequestToMerge(val pullRequest: PullRequest, val method: PullRequestMergeMethod?)

class GitHubClient(private val apolloClient: ApolloClient) {

    /**
     * Returns null if the repository or pull request doesn't exist, or the token can't see it: GitHub reports both the
     * same way. Any other failure throws an [com.apollographql.apollo.exception.ApolloException].
     */
    suspend fun getPullRequest(owner: String, repo: String, number: Int): PullRequest? {
        val query = GetPullRequestQuery(owner, repo, number)
        val response = apolloClient.query(query).execute()
        response.exception?.let { throw it }
        val errors = response.errors.orEmpty().filterNot { it.nonStandardFields?.get("type") == "NOT_FOUND" }
        if (errors.isNotEmpty()) throw ApolloGraphQLException(errors)
        return response.data?.repository?.pullRequest?.pullRequestFields?.toPullRequest()
    }

    /**
     * Throws an [IllegalArgumentException] if [id] is something other than a pull request, and an
     * [com.apollographql.apollo.exception.ApolloException] on any other failure, which includes an id GitHub doesn't
     * know.
     */
    suspend fun getPullRequestDetail(id: String): PullRequestDetail {
        val response = apolloClient.query(GetPullRequestDetailQuery(id)).execute()
        response.exception?.let { throw it }
        if (!response.errors.isNullOrEmpty()) throw ApolloGraphQLException(response.errors!!)
        val pr = requireNotNull(response.data?.node?.onPullRequest) { "$id isn't a pull request" }
        return PullRequestDetail(
            pullRequest = pr.pullRequestFields.toPullRequest(),
            body = pr.body,
            additions = pr.additions,
            deletions = pr.deletions,
            changedFiles = pr.changedFiles,
            checks = pr.statusCheckRollup?.contexts?.nodes.orEmpty().mapNotNull { it?.toPullRequestCheck() },
        )
    }

    suspend fun getOpenPullRequests(): List<PullRequest> {
        val query = GetOpenPullRequestsQuery("is:pr is:open org:nvor-labs")
        val response = apolloClient.query(query).execute()
        response.exception?.let { throw it }
        if (!response.errors.isNullOrEmpty()) throw ApolloGraphQLException(response.errors!!)
        return response.data?.search?.nodes.orEmpty().mapNotNull {
            it?.onPullRequest?.pullRequestFields?.toPullRequest()
        }
    }

    /**
     * The pull request with this node ID as it is now, or null if the ID is something else's. Errors, such as GitHub
     * not finding the ID, throw an [com.apollographql.apollo.exception.ApolloException].
     */
    suspend fun getPullRequestToMerge(id: String): PullRequestToMerge? {
        val response = apolloClient.query(GetPullRequestToMergeQuery(id)).execute()
        response.exception?.let { throw it }
        if (!response.errors.isNullOrEmpty()) throw ApolloGraphQLException(response.errors!!)
        val node = response.data?.node?.onPullRequest ?: return null
        val method =
            when {
                node.repository.squashMergeAllowed -> PullRequestMergeMethod.SQUASH
                node.repository.mergeCommitAllowed -> PullRequestMergeMethod.MERGE
                node.repository.rebaseMergeAllowed -> PullRequestMergeMethod.REBASE
                else -> null
            }
        return PullRequestToMerge(node.pullRequestFields.toPullRequest(), method)
    }

    /** Merges the pull request if its head is still [headRefOid]. */
    suspend fun mergePullRequest(id: String, headRefOid: String, method: PullRequestMergeMethod): MergeResult =
        mutate(MergePullRequestMutation(id, headRefOid, method), MergeResult.Merged)

    /** Has GitHub merge the pull request once it can, if its head is still [headRefOid]. */
    suspend fun enableAutoMerge(id: String, headRefOid: String, method: PullRequestMergeMethod): MergeResult =
        mutate(EnablePullRequestAutoMergeMutation(id, headRefOid, method), MergeResult.AutoMergeEnabled)

    /** Returns [done], or GitHub's own words for why not. */
    private suspend fun <D : Mutation.Data> mutate(mutation: Mutation<D>, done: MergeResult): MergeResult {
        val response = apolloClient.mutation(mutation).execute()
        response.exception?.let { throw it }
        val errors = response.errors.orEmpty()
        return if (errors.isEmpty()) done else MergeResult.Refused(errors.joinToString("\n") { it.message })
    }
}

internal fun PullRequestFields.toPullRequest() =
    PullRequest(
        id,
        repo = repository.nameWithOwner,
        number,
        title,
        url,
        author = author?.login,
        state =
            when {
                state == ApolloPullRequestState.MERGED -> PullRequestState.MERGED
                state == ApolloPullRequestState.CLOSED -> PullRequestState.CLOSED
                isDraft -> PullRequestState.DRAFT
                else -> PullRequestState.OPEN
            },
        baseRefName,
        headRefName,
        headRefOid,
        statusCheckRollupState =
            when (statusCheckRollup?.state) {
                StatusState.EXPECTED -> PullRequestCheckState.EXPECTED
                StatusState.ERROR -> PullRequestCheckState.ERROR
                StatusState.FAILURE -> PullRequestCheckState.FAILURE
                StatusState.PENDING -> PullRequestCheckState.PENDING
                StatusState.SUCCESS -> PullRequestCheckState.SUCCESS
                StatusState.UNKNOWN__ -> null
                null -> null
            },
        mergeableState =
            when (mergeable) {
                MergeableState.MERGEABLE -> PullRequestMergeableState.MERGEABLE
                MergeableState.CONFLICTING -> PullRequestMergeableState.CONFLICTING
                MergeableState.UNKNOWN -> PullRequestMergeableState.UNKNOWN
                MergeableState.UNKNOWN__ -> PullRequestMergeableState.UNKNOWN
            },
        mergeStateStatus = mergeStateStatus.toPullRequestMergeStateStatus(),
        autoMergeRequestEnabledAt = autoMergeRequest?.enabledAt,
        viewerCanEnableAutoMerge,
        mergeAction = mergeAction(),
        updatedAt,
    )

private fun GetPullRequestDetailQuery.Node1.toPullRequestCheck(): PullRequestCheck? =
    onCheckRun?.let { PullRequestCheck(it.name, it.toPullRequestCheckStatus(), it.detailsUrl) }
        ?: onStatusContext?.let { PullRequestCheck(it.context, it.state.toPullRequestCheckStatus(), it.targetUrl) }

private fun GetPullRequestDetailQuery.OnCheckRun.toPullRequestCheckStatus() =
    if (status != CheckStatusState.COMPLETED) {
        PullRequestCheckStatus.PENDING
    } else {
        when (conclusion) {
            CheckConclusionState.SUCCESS -> PullRequestCheckStatus.SUCCESS
            CheckConclusionState.NEUTRAL -> PullRequestCheckStatus.NEUTRAL
            CheckConclusionState.SKIPPED -> PullRequestCheckStatus.NEUTRAL
            CheckConclusionState.FAILURE -> PullRequestCheckStatus.FAILURE
            CheckConclusionState.TIMED_OUT -> PullRequestCheckStatus.FAILURE
            CheckConclusionState.CANCELLED -> PullRequestCheckStatus.FAILURE
            CheckConclusionState.ACTION_REQUIRED -> PullRequestCheckStatus.FAILURE
            CheckConclusionState.STARTUP_FAILURE -> PullRequestCheckStatus.FAILURE
            CheckConclusionState.STALE -> PullRequestCheckStatus.FAILURE
            CheckConclusionState.UNKNOWN__ -> PullRequestCheckStatus.NEUTRAL
            null -> PullRequestCheckStatus.NEUTRAL
        }
    }

private fun StatusState.toPullRequestCheckStatus() =
    when (this) {
        StatusState.EXPECTED -> PullRequestCheckStatus.PENDING
        StatusState.PENDING -> PullRequestCheckStatus.PENDING
        StatusState.SUCCESS -> PullRequestCheckStatus.SUCCESS
        StatusState.FAILURE -> PullRequestCheckStatus.FAILURE
        StatusState.ERROR -> PullRequestCheckStatus.FAILURE
        StatusState.UNKNOWN__ -> PullRequestCheckStatus.NEUTRAL
    }

@Suppress("DEPRECATION") // DRAFT is deprecated, but a `when` over every value still has to name it.
private fun MergeStateStatus.toPullRequestMergeStateStatus() =
    when (this) {
        MergeStateStatus.BEHIND -> PullRequestMergeStateStatus.BEHIND
        MergeStateStatus.BLOCKED -> PullRequestMergeStateStatus.BLOCKED
        MergeStateStatus.CLEAN -> PullRequestMergeStateStatus.CLEAN
        MergeStateStatus.DIRTY -> PullRequestMergeStateStatus.DIRTY
        MergeStateStatus.DRAFT -> PullRequestMergeStateStatus.DRAFT
        MergeStateStatus.HAS_HOOKS -> PullRequestMergeStateStatus.HAS_HOOKS
        MergeStateStatus.UNKNOWN -> PullRequestMergeStateStatus.UNKNOWN
        MergeStateStatus.UNSTABLE -> PullRequestMergeStateStatus.UNSTABLE
        MergeStateStatus.UNKNOWN__ -> PullRequestMergeStateStatus.UNKNOWN
    }
