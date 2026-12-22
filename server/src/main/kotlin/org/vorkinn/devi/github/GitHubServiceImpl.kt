package org.vorkinn.devi.github

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class GitHubServiceImpl(private val prs: StateFlow<List<PullRequest>>, private val gitHub: GitHubClient) :
    GitHubService {
    override fun pullRequests(): Flow<List<PullRequest>> = prs

    override suspend fun pullRequestDetail(id: String): PullRequestDetail = gitHub.getPullRequestDetail(id)
}
