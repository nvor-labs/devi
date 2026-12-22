package org.vorkinn.devi.github

import io.ktor.server.application.install
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlinx.rpc.krpc.ktor.client.installKrpc
import kotlinx.rpc.krpc.ktor.client.rpc
import kotlinx.rpc.krpc.ktor.server.Krpc
import kotlinx.rpc.krpc.ktor.server.rpc
import kotlinx.rpc.krpc.serialization.json.json
import kotlinx.rpc.withService

class GitHubServiceImplTest {

    private val unreachableGitHub = GitHubClient(gitHubApolloClient("test-token", "http://127.0.0.1:1"))

    @Test
    fun `client receives current pull requests and then updates`() = testApplication {
        val open =
            PullRequest(
                id = "PR_1",
                repo = "nvor-labs/devi",
                number = 1,
                title = "Add webhooks",
                url = "https://github.com/nvor-labs/devi/pull/1",
                author = "nvorkinn",
                state = PullRequestState.OPEN,
                baseRefName = "main",
                headRefName = "feature/add-webhooks",
                headRefOid = "0123456789abcdef0123456789abcdef01234567",
                statusCheckRollupState = PullRequestCheckState.PENDING,
                mergeableState = PullRequestMergeableState.MERGEABLE,
                mergeStateStatus = PullRequestMergeStateStatus.BLOCKED,
                autoMergeRequestEnabledAt = Instant.parse("2026-01-02T03:04:05Z"),
                viewerCanEnableAutoMerge = true,
                mergeAction = MergeAction.MergeWhenGreen,
                updatedAt = Instant.parse("2026-01-02T03:04:06Z"),
            )
        val merged =
            open.copy(
                author = null,
                state = PullRequestState.MERGED,
                statusCheckRollupState = null,
                autoMergeRequestEnabledAt = null,
            )
        val prs = MutableStateFlow(listOf(open))
        install(Krpc)
        routing {
            rpc("/rpc") {
                rpcConfig { serialization { json() } }
                registerService<GitHubService> { GitHubServiceImpl(prs, unreachableGitHub) }
            }
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc")

        val received =
            withTimeout(10.seconds) {
                rpcClient
                    .withService<GitHubService>()
                    .pullRequests()
                    // Update only once the first list has arrived, as a StateFlow drops values nobody has collected
                    // yet.
                    .onEach { if (it == listOf(open)) prs.value = listOf(merged) }
                    .take(2)
                    .toList()
            }

        assertEquals(listOf(listOf(open), listOf(merged)), received)
    }
}
