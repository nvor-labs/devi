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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.rpc.krpc.ktor.server.Krpc
import kotlinx.rpc.krpc.ktor.server.rpc
import kotlinx.rpc.krpc.serialization.json.json
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.PullRequestMergeableState
import org.vorkinn.devi.github.PullRequestState
import kotlin.time.Instant

const val TOKEN = "test-token"

/** Runs [block] against a local server which serves [pullRequests] to requests carrying [TOKEN]. */
fun withServer(pullRequests: Flow<List<PullRequest>>, block: (url: String) -> Unit) {
    val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") {
        intercept(ApplicationCallPipeline.Plugins) {
            if (call.request.header(HttpHeaders.Authorization) != "Bearer $TOKEN") {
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
                    }
                }
            }
        }
    }.start()
    try {
        val port = runBlocking { server.engine.resolvedConnectors().first().port }
        block("ws://127.0.0.1:$port/rpc")
    } finally {
        server.stop()
    }
}

fun pullRequest(number: Int, title: String) = PullRequest(
    number = number,
    title = title,
    url = "https://github.com/nvor-labs/devi/pull/$number",
    author = null,
    state = PullRequestState.OPEN,
    baseRefName = "main",
    headRefName = "feature/$number",
    statusCheckRollupState = null,
    mergeableState = PullRequestMergeableState.MERGEABLE,
    autoMergeRequestEnabledAt = null,
    viewerCanEnableAutoMerge = false,
    updatedAt = Instant.parse("2026-01-02T03:04:05Z"),
)
