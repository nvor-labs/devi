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
import kotlinx.rpc.withService
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerService
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceService
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestDetail
import org.vorkinn.devi.notifications.NotificationService
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.ReleaseService
import org.vorkinn.devi.releases.StartResult

private val FIRST_RETRY_DELAY = 1.seconds
private val MAX_RETRY_DELAY = 30.seconds
private val REGISTER_TIMEOUT = 30.seconds
private val DETAIL_TIMEOUT = 30.seconds
private val ANSWER_TIMEOUT = 30.seconds

private val NOT_KNOWN_TO_HAVE_STARTED =
    StartResult.Refused(
        "No answer from the server. It may have started all the same, so check GitHub before trying again"
    )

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

    /** The open pull requests, for as long as this is collected. */
    fun pullRequests(): Flow<List<PullRequest>> = following { withService<GitHubService>().pullRequests() }

    /** The tablets of every environment, for as long as this is collected. */
    fun devices(): Flow<List<Device>> = following { withService<DeviceService>().devices() }

    /** The containers on every environment's host, for as long as this is collected. */
    fun containers(): Flow<List<Container>> = following { withService<ContainerService>().containers() }

    /** The projects with release workflows, for as long as this is collected. */
    fun projects(): Flow<List<Project>> = following { withService<ReleaseService>().projects() }

    /**
     * What [subscribe] returns, over a connection of its own. A connection which fails or ends is replaced by a new
     * one, after a delay which doubles from one attempt to the next until something is received again.
     */
    private fun <T> following(subscribe: KtorRpcClient.() -> Flow<T>): Flow<T> = flow {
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

    /** [GitHubService.pullRequestDetail] over a connection of its own, giving up after 30 seconds. */
    suspend fun pullRequestDetail(id: String): PullRequestDetail =
        withTimeout(DETAIL_TIMEOUT) { connected { withService<GitHubService>().pullRequestDetail(id) } }

    /**
     * Has the server send this installation's notifications. Returns once it has taken the ID, trying again until it
     * does, with the same delays as [pullRequests].
     */
    @Suppress("TooGenericExceptionCaught") // Whatever fails, it has to be tried again.
    suspend fun register(installationId: String) {
        var retryDelay = FIRST_RETRY_DELAY
        while (true) {
            try {
                withTimeout(REGISTER_TIMEOUT) {
                    connected { withService<NotificationService>().register(installationId) }
                }
                return
            } catch (e: Exception) {
                // A lost connection arrives as a CancellationException, so only stop if the caller has cancelled.
                currentCoroutineContext().ensureActive()
                println("Couldn't register for notifications: $e")
            }
            delay(retryDelay)
            retryDelay = minOf(retryDelay * 2, MAX_RETRY_DELAY)
        }
    }

    /**
     * Has the server merge the pull request, as [GitHubService.merge] describes. It's asked once: without an answer, it
     * may have been merged all the same, which the reason of the [MergeResult.Refused] returned says.
     */
    suspend fun merge(id: String, headRefOid: String): MergeResult =
        askOnce(
            "merge $id",
            unanswered =
                MergeResult.Refused("No answer from the server, so check the pull request before trying again"),
        ) {
            connected { withService<GitHubService>().merge(id, headRefOid) }
        }

    /**
     * Has the server publish a release, as [ReleaseService.release] describes. It's asked once: without an answer, it
     * may have started all the same, which the reason of the [StartResult.Refused] returned says.
     */
    suspend fun release(repo: String, tag: String, commit: String): StartResult =
        askOnce("release $repo $tag", NOT_KNOWN_TO_HAVE_STARTED) {
            connected { withService<ReleaseService>().release(repo, tag, commit) }
        }

    /** Has the server start a promotion, as [ReleaseService.promote] describes. It's asked once, as in [release]. */
    suspend fun promote(repo: String, tag: String): StartResult =
        askOnce("promote $repo $tag", NOT_KNOWN_TO_HAVE_STARTED) {
            connected { withService<ReleaseService>().promote(repo, tag) }
        }

    /** Runs [block] over a new connection, which is closed afterwards. */
    private suspend fun <T> connected(block: suspend KtorRpcClient.() -> T): T {
        val token = accessToken()
        val rpcClient = httpClient.rpc(url) { token?.let { bearerAuth(it) } }
        try {
            return rpcClient.block()
        } finally {
            rpcClient.close()
        }
    }
}

/** What [ask] returns, or [unanswered] if it fails or takes over 30 seconds. */
@Suppress("TooGenericExceptionCaught") // Whatever fails, the user has to be told.
private suspend fun <T> askOnce(what: String, unanswered: T, ask: suspend () -> T): T =
    try {
        withTimeout(ANSWER_TIMEOUT) { ask() }
    } catch (e: Exception) {
        // A lost connection or a timeout is a CancellationException, so only stop if the caller has cancelled.
        currentCoroutineContext().ensureActive()
        println("Couldn't $what: $e")
        unanswered
    }
