package org.vorkinn.devi

import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import io.ktor.client.request.bearerAuth
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlinx.rpc.krpc.ktor.client.installKrpc
import kotlinx.rpc.krpc.ktor.client.rpc
import kotlinx.rpc.krpc.serialization.json.json
import kotlinx.rpc.withService
import org.vorkinn.devi.github.GitHubClient
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.enqueueSearchResult
import org.vorkinn.devi.github.gitHubApolloClient
import org.vorkinn.devi.github.pullRequestJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ApplicationTest {

    private val serverError = MockResponse.Builder().statusCode(500).build()

    @Test
    fun `open pull requests keep reaching clients over RPC when a fetch fails`() = testApplication {
        val gitHub = MockServer()
        gitHub.enqueue(serverError)
        gitHub.enqueueSearchResult(pullRequestJson(number = 1))
        val apolloClient = gitHubApolloClient("test-token", gitHub.url())
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(apolloClient),
                refreshInterval = 50.milliseconds,
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }.rpc("/rpc") { bearerAuth(identityProvider.token()) }

        val received = withTimeout(10.seconds) {
            rpcClient.withService<GitHubService>().pullRequests()
                .map { prs -> prs.map { it.number } }
                // Clients see an empty list until the first fetch that succeeds.
                .dropWhile { it.isEmpty() }
                .onEach {
                    if (it == listOf(1)) {
                        gitHub.enqueue(serverError)
                        gitHub.enqueueSearchResult(pullRequestJson(number = 2))
                    }
                }
                .take(2)
                .toList()
        }

        assertEquals(listOf(listOf(1), listOf(2)), received)
    }
}
