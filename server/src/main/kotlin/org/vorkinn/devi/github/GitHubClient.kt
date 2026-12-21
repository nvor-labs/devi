package org.vorkinn.devi.github

import com.apollographql.apollo.ApolloClient
import org.vorkinn.devi.github.graphql.GetPullRequestQuery
import org.vorkinn.devi.github.graphql.type.MergeableState
import org.vorkinn.devi.github.graphql.type.StatusState
import org.vorkinn.devi.github.graphql.type.PullRequestState as ApolloPullRequestState

class GitHubClient(private val apolloClient: ApolloClient) {

    suspend fun getPullRequest(owner: String, repo: String, number: Int) : PullRequest? {
        val query = GetPullRequestQuery(owner, repo, number)
        val response = apolloClient.query(query).execute()
        val pr = response.data?.repository?.pullRequest ?: return null
        return pr.toPullRequest()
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