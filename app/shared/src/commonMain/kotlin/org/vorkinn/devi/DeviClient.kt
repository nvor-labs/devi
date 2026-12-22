package org.vorkinn.devi

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import kotlinx.rpc.withService
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerService
import org.vorkinn.devi.containers.RestartResult
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceService
import org.vorkinn.devi.devices.ScreenshotResult
import org.vorkinn.devi.devices.UpdateResult
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestDetail
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostService
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.ReleaseService
import org.vorkinn.devi.releases.StartResult

private val DETAIL_TIMEOUT = 30.seconds
private val ANSWER_TIMEOUT = 30.seconds

/** Longer than the server waits for the tablet, for the picture to come over too. */
private val SCREENSHOT_TIMEOUT = 30.seconds

/** Longer than the server waits for the tablet, which has more to tell than that there was no answer. */
private val UPDATE_TIMEOUT = 90.seconds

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
    firstRetryDelay: Duration = FIRST_RETRY_DELAY,
) {

    private val server = ServerConnections(accessToken, url, pingInterval, firstRetryDelay)

    val notifications = NotificationClient(server)

    /** The open pull requests, for as long as this is collected. */
    fun pullRequests(): Flow<List<PullRequest>> = server.following { withService<GitHubService>().pullRequests() }

    /** The tablets of every environment, for as long as this is collected. */
    fun devices(): Flow<List<Device>> = server.following { withService<DeviceService>().devices() }

    /** Has the server take a picture of a tablet's screen, as [DeviceService.screenshot] describes. */
    suspend fun screenshot(id: String): ScreenshotResult =
        server.askedOnce(SCREENSHOT_TIMEOUT) { withService<DeviceService>().screenshot(id) }
            ?: ScreenshotResult.Refused("No answer from the server")

    /** Has the server tell a tablet to check for an update, as [DeviceService.checkForUpdate] describes. */
    suspend fun checkForUpdate(id: String): UpdateResult =
        server.askedOnce(UPDATE_TIMEOUT) { withService<DeviceService>().checkForUpdate(id) }
            ?: UpdateResult.Refused("No answer from the server. The tablet may be checking all the same")

    /** The containers on every environment's host, for as long as this is collected. */
    fun containers(): Flow<List<Container>> = server.following { withService<ContainerService>().containers() }

    /** The Pis and servers on the tailnet, for as long as this is collected. */
    fun hosts(): Flow<List<Host>> = server.following { withService<HostService>().hosts() }

    /** The projects with release workflows, for as long as this is collected. */
    fun projects(): Flow<List<Project>> = server.following { withService<ReleaseService>().projects() }

    /** [GitHubService.pullRequestDetail] over a connection of its own, giving up after 30 seconds. */
    suspend fun pullRequestDetail(id: String): PullRequestDetail =
        withTimeout(DETAIL_TIMEOUT) { server.connected { withService<GitHubService>().pullRequestDetail(id) } }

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
