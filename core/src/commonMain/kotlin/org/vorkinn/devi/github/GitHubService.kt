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
}
