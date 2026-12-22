package org.vorkinn.devi.github

import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.exception.ApolloGraphQLException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger(GitHubServiceImpl::class.java)

class GitHubServiceImpl(private val prs: StateFlow<List<PullRequest>>, private val gitHub: GitHubClient) :
    GitHubService {
    override fun pullRequests(): Flow<List<PullRequest>> = prs

    override suspend fun pullRequestDetail(id: String): PullRequestDetail = gitHub.getPullRequestDetail(id)

    override suspend fun merge(id: String, headRefOid: String): MergeResult =
        try {
            val target = gitHub.getPullRequestToMerge(id)
            when {
                target == null -> MergeResult.Refused("There's no such pull request")
                // GitHub checks this too, but what it says about the newer commits mustn't decide what happens to
                // these.
                target.pullRequest.headRefOid != headRefOid ->
                    MergeResult.Refused("Commits have been pushed since you looked, so check them first")
                else -> merge(target, headRefOid)
            }
        } catch (e: ApolloGraphQLException) {
            MergeResult.Refused(e.error.message)
        } catch (e: ApolloException) {
            log.error("Couldn't fetch {} to merge it", id, e)
            MergeResult.Refused("Couldn't read the pull request from GitHub")
        }

    private suspend fun merge(target: PullRequestToMerge, headRefOid: String): MergeResult {
        val action = target.pullRequest.mergeAction
        val method = target.method
        return when {
            action is MergeAction.Disabled -> MergeResult.Refused(action.reason)
            method == null -> MergeResult.Refused("The repository doesn't allow any way of merging")
            else ->
                try {
                    if (action == MergeAction.Merge) {
                        gitHub.mergePullRequest(target.pullRequest.id, headRefOid, method)
                    } else {
                        gitHub.enableAutoMerge(target.pullRequest.id, headRefOid, method)
                    }
                } catch (e: ApolloException) {
                    log.error("No answer from GitHub to merging {}", target.pullRequest.url, e)
                    MergeResult.Refused("GitHub didn't confirm it, so check the pull request before trying again")
                }
        }
    }
}
