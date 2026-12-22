package org.vorkinn.devi.github

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc

@Rpc
interface GitHubService {
    fun pullRequests(): Flow<List<PullRequest>>

    /**
     * Asks GitHub for one pull request with its description, size and checks. The answer is as GitHub has it now, and
     * isn't followed: ask again to see changes.
     *
     * @param id the pull request's [PullRequest.id]
     * @throws Exception if there is no pull request with that ID, or GitHub can't be asked
     */
    suspend fun pullRequestDetail(id: String): PullRequestDetail

    /**
     * Merges the pull request, or turns on auto-merge if its checks are still running, going by what GitHub says about
     * it now rather than what the list last showed.
     *
     * @param id the pull request's [PullRequest.id]
     * @param headRefOid the [PullRequest.headRefOid] the user was looking at. Nothing is done if the branch has moved
     *   on, so that commits pushed since are never merged unseen. Auto-merge, once on, does merge later commits.
     */
    suspend fun merge(id: String, headRefOid: String): MergeResult
}
