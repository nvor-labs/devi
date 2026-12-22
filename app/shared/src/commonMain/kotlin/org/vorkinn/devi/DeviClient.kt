package org.vorkinn.devi

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import kotlinx.rpc.withService
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerService
import org.vorkinn.devi.containers.RestartResult
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceService
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestDetail
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostService
import org.vorkinn.devi.notifications.NotificationService
import org.vorkinn.devi.notifications.SentNotification
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.ReleaseService
import org.vorkinn.devi.releases.StartResult

private val REGISTER_TIMEOUT = 30.seconds
private val DETAIL_TIMEOUT = 30.seconds
private val ANSWER_TIMEOUT = 30.seconds

private val NOT_KNOWN_TO_HAVE_STARTED =
    StartResult.Refused(
        "No answer from the server. It may have started all the same, so check GitHub before trying again"
    )

/** Longer than the server waits for the host, which has more to tell than that there was no answer. */
private val RESTART_TIMEOUT = 75.seconds

class DeviClient(
    accessToken: suspend () -> String? = { null },
    url: String = "wss://devi.vorkinn.org/rpc",
    pingInterval: Duration = 15.seconds,
) {

    private val server = ServerConnections(accessToken, url, pingInterval)

    /** The open pull requests, for as long as this is collected. */
    fun pullRequests(): Flow<List<PullRequest>> = server.following { withService<GitHubService>().pullRequests() }

    /** The tablets of every environment, for as long as this is collected. */
    fun devices(): Flow<List<Device>> = server.following { withService<DeviceService>().devices() }

    /** The containers on every environment's host, for as long as this is collected. */
    fun containers(): Flow<List<Container>> = server.following { withService<ContainerService>().containers() }

    /** The Pis and servers on the tailnet, for as long as this is collected. */
    fun hosts(): Flow<List<Host>> = server.following { withService<HostService>().hosts() }

    /** The projects with release workflows, for as long as this is collected. */
    fun projects(): Flow<List<Project>> = server.following { withService<ReleaseService>().projects() }

    /** The latest notifications, newest first, for as long as this is collected. */
    fun notifications(): Flow<List<SentNotification>> = server.following {
        withService<NotificationService>().notifications()
    }

    /** [GitHubService.pullRequestDetail] over a connection of its own, giving up after 30 seconds. */
    suspend fun pullRequestDetail(id: String): PullRequestDetail =
        withTimeout(DETAIL_TIMEOUT) { server.connected { withService<GitHubService>().pullRequestDetail(id) } }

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
                    server.connected { withService<NotificationService>().register(installationId) }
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
        server.askedOnce(ANSWER_TIMEOUT) { withService<GitHubService>().merge(id, headRefOid) }
            ?: MergeResult.Refused("No answer from the server, so check the pull request before trying again")

    /**
     * Has the server restart [container], as [ContainerService.restart] describes. Like [merge] it's asked once, and
     * without an answer it may have been restarted all the same. Restarting the server's own container never gets one.
     */
    suspend fun restart(container: Container): RestartResult =
        server.askedOnce(RESTART_TIMEOUT) {
            withService<ContainerService>().restart(container.environment, container.host, container.name)
        } ?: RestartResult.Refused("No answer from the server, so check the container before trying again")

    /**
     * Has the server publish a release, as [ReleaseService.release] describes. It's asked once: without an answer, it
     * may have started all the same, which the reason of the [StartResult.Refused] returned says.
     */
    suspend fun release(repo: String, tag: String, commit: String): StartResult =
        server.askedOnce(ANSWER_TIMEOUT) { withService<ReleaseService>().release(repo, tag, commit) }
            ?: NOT_KNOWN_TO_HAVE_STARTED

    /** Has the server start a promotion, as [ReleaseService.promote] describes. It's asked once, as in [release]. */
    suspend fun promote(repo: String, tag: String): StartResult =
        server.askedOnce(ANSWER_TIMEOUT) { withService<ReleaseService>().promote(repo, tag) }
            ?: NOT_KNOWN_TO_HAVE_STARTED
}
