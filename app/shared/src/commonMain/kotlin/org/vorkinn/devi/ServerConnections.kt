package org.vorkinn.devi

import io.ktor.client.request.bearerAuth
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withTimeout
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
    val firstRetryDelay: Duration,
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
        var retryDelay = firstRetryDelay
        while (true) {
            emitAll(
                flow { connected { emitAll(subscribe()) } }
                    .onEach { retryDelay = firstRetryDelay }
                    // kRPC reports a lost connection as a CancellationException. catch handles that one too, and
                    // still lets the collector's own cancellation through.
                    .catch { println("Lost the connection to the server: $it") }
            )
            delay(retryDelay)
            retryDelay = minOf(retryDelay * 2, MAX_RETRY_DELAY)
        }
    }

    /** What [ask] returns, over a connection of its own, or null if it fails or takes longer than [timeout]. */
    @Suppress("TooGenericExceptionCaught") // Whatever fails, the user has to be told.
    suspend fun <T : Any> askedOnce(timeout: Duration, ask: suspend KtorRpcClient.() -> T): T? =
        try {
            withTimeout(timeout) { connected(ask) }
        } catch (e: Exception) {
            // A lost connection or a timeout is a CancellationException, so only stop if the caller has cancelled.
            currentCoroutineContext().ensureActive()
            println("No answer from the server: $e")
            null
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
