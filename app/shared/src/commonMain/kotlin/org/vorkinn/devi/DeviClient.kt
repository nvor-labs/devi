package org.vorkinn.devi

import io.ktor.client.request.bearerAuth
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.rpc.krpc.ktor.client.installKrpc
import kotlinx.rpc.krpc.ktor.client.rpc
import kotlinx.rpc.krpc.serialization.json.json
import kotlinx.rpc.withService
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.PullRequest

private val FIRST_RETRY_DELAY = 1.seconds
private val MAX_RETRY_DELAY = 30.seconds

class DeviClient(
    private val accessToken: suspend () -> String? = { null },
    private val url: String = "wss://devi.vorkinn.org/rpc",
    pingInterval: Duration = 15.seconds,
) {

    private val httpClient =
        pingingHttpClient(pingInterval) {
            installKrpc {
                serialization { json() }
            }
        }

    /**
     * The open pull requests, for as long as this is collected. A connection which fails or ends is replaced by a new
     * one, after a delay which doubles from one attempt to the next until something is received again.
     */
    fun pullRequests(): Flow<List<PullRequest>> = flow {
        var retryDelay = FIRST_RETRY_DELAY
        while (true) {
            emitAll(
                connection()
                    .onEach { retryDelay = FIRST_RETRY_DELAY }
                    // kRPC reports a lost connection as a CancellationException. catch handles that one too, and
                    // still lets the collector's own cancellation through.
                    .catch { println("Lost the connection to the server: $it") }
            )
            delay(retryDelay)
            retryDelay = minOf(retryDelay * 2, MAX_RETRY_DELAY)
        }
    }

    /** The pull requests over one new connection, which is closed once this is no longer collected. */
    private fun connection(): Flow<List<PullRequest>> = flow {
        val token = accessToken()
        val rpcClient = httpClient.rpc(url) { token?.let { bearerAuth(it) } }
        try {
            emitAll(rpcClient.withService<GitHubService>().pullRequests())
        } finally {
            rpcClient.close()
        }
    }
}
