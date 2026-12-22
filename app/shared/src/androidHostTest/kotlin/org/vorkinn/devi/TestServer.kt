package org.vorkinn.devi

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.header
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import java.net.ServerSocket
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.rpc.krpc.ktor.server.Krpc
import kotlinx.rpc.krpc.ktor.server.rpc
import kotlinx.rpc.krpc.serialization.json.json
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerService
import org.vorkinn.devi.containers.RestartResult
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.DeviceService
import org.vorkinn.devi.devices.ScreenshotResult
import org.vorkinn.devi.devices.UpdateResult
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.MergeAction
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestCheck
import org.vorkinn.devi.github.PullRequestDetail
import org.vorkinn.devi.github.PullRequestMergeStateStatus
import org.vorkinn.devi.github.PullRequestMergeableState
import org.vorkinn.devi.github.PullRequestState
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostService
import org.vorkinn.devi.notifications.AnswerResult
import org.vorkinn.devi.notifications.NotificationService
import org.vorkinn.devi.notifications.SentNotification
import org.vorkinn.devi.releases.Job
import org.vorkinn.devi.releases.Project
import org.vorkinn.devi.releases.ReleaseService
import org.vorkinn.devi.releases.StartResult

const val TOKEN = "test-token"

/**
 * Runs [block] against a local server on [port] (0 picks a free one) which serves [pullRequests], [devices],
 * [containers], [hosts], [notifications] and [projects] to requests carrying [token].
 */
fun withServer(
    pullRequests: Flow<List<PullRequest>>,
    port: Int = 0,
    token: String = TOKEN,
    register: suspend (installationId: String) -> Unit = {},
    detail: suspend (id: String) -> PullRequestDetail = { error("No detail of $it") },
    merge: suspend (id: String, headRefOid: String) -> MergeResult = { _, _ -> MergeResult.Merged },
    restart: suspend (environment: DeviceEnvironment, host: String, name: String) -> RestartResult = { _, _, _ ->
        RestartResult.Restarted
    },
    devices: Flow<List<Device>> = flowOf(emptyList()),
    screenshot: suspend (id: String) -> ScreenshotResult = { ScreenshotResult.Refused("No screenshot of $it") },
    checkForUpdate: suspend (id: String) -> UpdateResult = { UpdateResult.Refused("No update of $it") },
    containers: Flow<List<Container>> = flowOf(emptyList()),
    hosts: Flow<List<Host>> = flowOf(emptyList()),
    notifications: Flow<List<SentNotification>> = flowOf(emptyList()),
    answer: suspend (id: String, choice: String) -> AnswerResult = { _, _ -> AnswerResult.TAKEN },
    projects: Flow<List<Project>> = flowOf(emptyList()),
    jobs: Flow<Map<Long, List<Job>>> = flowOf(emptyMap()),
    release: suspend (repo: String, tag: String, commit: String) -> StartResult = { _, _, _ -> StartResult.Started },
    promote: suspend (repo: String, tag: String) -> StartResult = { _, _ -> StartResult.Started },
    block: (url: String) -> Unit,
) {
    val server =
        embeddedServer(Netty, port = port, host = "127.0.0.1") {
                intercept(ApplicationCallPipeline.Plugins) {
                    if (call.request.header(HttpHeaders.Authorization) != "Bearer $token") {
                        call.respond(HttpStatusCode.Unauthorized)
                        finish()
                    }
                }
                install(Krpc)
                routing {
                    rpc("/rpc") {
                        rpcConfig { serialization { json() } }
                        registerService<GitHubService> {
                            object : GitHubService {
                                override fun pullRequests() = pullRequests

                                override suspend fun pullRequestDetail(id: String) = detail.invoke(id)

                                override suspend fun merge(id: String, headRefOid: String) =
                                    merge.invoke(id, headRefOid)
                            }
                        }
                        registerService<DeviceService> {
                            object : DeviceService {
                                override fun devices() = devices

                                override suspend fun screenshot(id: String) = screenshot.invoke(id)

                                override suspend fun checkForUpdate(id: String) = checkForUpdate.invoke(id)
                            }
                        }
                        registerService<ContainerService> {
                            object : ContainerService {
                                override fun containers() = containers

                                override suspend fun restart(
                                    environment: DeviceEnvironment,
                                    host: String,
                                    name: String,
                                ) = restart.invoke(environment, host, name)
                            }
                        }
                        registerService<HostService> {
                            object : HostService {
                                override fun hosts() = hosts
                            }
                        }
                        registerService<ReleaseService> {
                            object : ReleaseService {
                                override fun projects() = projects

                                override fun jobs() = jobs

                                override suspend fun release(repo: String, tag: String, commit: String) =
                                    release.invoke(repo, tag, commit)

                                override suspend fun promote(repo: String, tag: String) = promote.invoke(repo, tag)
                            }
                        }
                        registerService<NotificationService> {
                            object : NotificationService {
                                override suspend fun register(installationId: String) = register.invoke(installationId)

                                override fun notifications() = notifications

                                override suspend fun answer(id: String, choice: String) = answer.invoke(id, choice)
                            }
                        }
                    }
                }
            }
            .start()
    try {
        val boundPort = runBlocking { server.engine.resolvedConnectors().first().port }
        block(serverUrl(boundPort))
    } finally {
        server.stop(gracePeriodMillis = 0, timeoutMillis = 500)
    }
}

fun serverUrl(port: Int) = "ws://127.0.0.1:$port/rpc"

/** A port nothing listens on, for a server which is started, stopped and started again. */
fun freePort(): Int = ServerSocket(0).use { it.localPort }

fun pullRequest(number: Int, title: String) =
    PullRequest(
        id = "PR_$number",
        repo = "nvor-labs/devi",
        number = number,
        title = title,
        url = "https://github.com/nvor-labs/devi/pull/$number",
        author = null,
        state = PullRequestState.OPEN,
        baseRefName = "main",
        headRefName = "feature/$number",
        headRefOid = "0123456789abcdef0123456789abcdef01234567",
        statusCheckRollupState = null,
        mergeableState = PullRequestMergeableState.MERGEABLE,
        mergeStateStatus = PullRequestMergeStateStatus.CLEAN,
        autoMergeRequestEnabledAt = null,
        viewerCanEnableAutoMerge = false,
        mergeAction = MergeAction.Merge,
        updatedAt = Instant.parse("2026-01-02T03:04:05Z"),
    )

fun detailOf(pr: PullRequest, vararg checks: PullRequestCheck, body: String = "Adds webhooks.") =
    PullRequestDetail(pr, body, additions = 12, deletions = 3, changedFiles = 4, checks = checks.toList())
