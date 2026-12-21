package org.vorkinn.devi.github

import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.exception.ApolloGraphQLException
import org.vorkinn.devi.github.graphql.GetPullRequestQuery
import org.vorkinn.devi.github.graphql.type.MergeableState
import org.vorkinn.devi.github.graphql.type.StatusState
import org.vorkinn.devi.github.graphql.type.PullRequestState as ApolloPullRequestState

class GitHubClient(private val apolloClient: ApolloClient) {

    /**
     * Returns null if the repository or pull request doesn't exist, or the token can't see it: GitHub reports both the
     * same way. Any other failure throws an [com.apollographql.apollo.exception.ApolloException].
     */
    suspend fun getPullRequest(owner: String, repo: String, number: Int) : PullRequest? {
        val query = GetPullRequestQuery(owner, repo, number)
        val response = apolloClient.query(query).execute()
        response.exception?.let { throw it }
        val errors = response.errors.orEmpty().filterNot { it.nonStandardFields?.get("type") == "NOT_FOUND" }
        if (errors.isNotEmpty()) throw ApolloGraphQLException(errors)
        return response.data?.repository?.pullRequest?.toPullRequest()
    }

}

internal fun GetPullRequestQuery.PullRequest.toPullRequest() = PullRequest(
    number,
    title,
    url,
    author = author?.login,
    state = when {
        state == ApolloPullRequestState.MERGED -> PullRequestState.MERGED
        state == ApolloPullRequestState.CLOSED -> PullRequestState.CLOSED
        isDraft -> PullRequestState.DRAFT
        else -> PullRequestState.OPEN
    },
    baseRefName,
    headRefName,
    statusCheckRollupState = when (statusCheckRollup?.state) {
        StatusState.EXPECTED -> PullRequestCheckState.EXPECTED
        StatusState.ERROR -> PullRequestCheckState.ERROR
        StatusState.FAILURE -> PullRequestCheckState.FAILURE
        StatusState.PENDING -> PullRequestCheckState.PENDING
        StatusState.SUCCESS -> PullRequestCheckState.SUCCESS
        StatusState.UNKNOWN__ -> null
        null -> null
    },
    mergeableState = when (mergeable) {
        MergeableState.MERGEABLE -> PullRequestMergeableState.MERGEABLE
        MergeableState.CONFLICTING -> PullRequestMergeableState.CONFLICTING
        MergeableState.UNKNOWN -> PullRequestMergeableState.UNKNOWN
        MergeableState.UNKNOWN__ -> PullRequestMergeableState.UNKNOWN
    },
    autoMergeRequestEnabledAt = autoMergeRequest?.enabledAt,
    viewerCanEnableAutoMerge,
    updatedAt,
)