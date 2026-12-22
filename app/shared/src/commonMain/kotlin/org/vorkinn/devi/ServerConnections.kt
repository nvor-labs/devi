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
import kotlinx.rpc.krpc.ktor.client.KtorRpcClient
import kotlinx.rpc.krpc.ktor.client.installKrpc
import kotlinx.rpc.krpc.ktor.client.rpc
import kotlinx.rpc.krpc.serialization.json.json

/** Doubles from one attempt to the next, up to [MAX_RETRY_DELAY]. */
internal val FIRST_RETRY_DELAY = 1.seconds
internal val MAX_RETRY_DELAY = 30.seconds

/** Connections to the server at [url], a new one for each thing which is asked of it. */
internal class ServerConnections(
    private val accessToken: suspend () -> String?,
    private val url: String,
    pingInterval: Duration,
) {
    private val httpClient =
        pingingHttpClient(pingInterval) {
            installKrpc {
                serialization { json() }
            }
        }

    /**
     * What [subscribe] returns, over a connection of its own. A connection which fails or ends is replaced by a new
     * one, after a delay which doubles from one attempt to the next until something is received again.
     */
    fun <T> following(subscribe: KtorRpcClient.() -> Flow<T>): Flow<T> = flow {
        var retryDelay = FIRST_RETRY_DELAY
        while (true) {
            emitAll(
                flow { connected { emitAll(subscribe()) } }
                    .onEach { retryDelay = FIRST_RETRY_DELAY }
                    // kRPC reports a lost connection as a CancellationException. catch handles that one too, and
                    // still lets the collector's own cancellation through.
                    .catch { println("Lost the connection to the server: $it") }
            )
            delay(retryDelay)
            retryDelay = minOf(retryDelay * 2, MAX_RETRY_DELAY)
        }
    }

    /** Runs [block] over a new connection, which is closed afterwards. */
    suspend fun <T> connected(block: suspend KtorRpcClient.() -> T): T {
        val token = accessToken()
        val rpcClient = httpClient.rpc(url) { token?.let { bearerAuth(it) } }
        try {
            return rpcClient.block()
        } finally {
            rpcClient.close()
        }
    }
}
