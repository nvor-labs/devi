package org.vorkinn.devi.github

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc

@Rpc
interface GitHubService {
    fun pullRequests(): Flow<List<PullRequest>>
}
