package org.vorkinn.devi

import com.apollographql.apollo.exception.ApolloException
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.routing.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.rpc.krpc.ktor.server.Krpc
import kotlinx.rpc.krpc.ktor.server.rpc
import kotlinx.rpc.krpc.serialization.json.json
import org.vorkinn.devi.github.GitHubClient
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.GitHubServiceImpl
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.gitHubApolloClient
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes


fun main() {
    embeddedServer(Netty, port = 8080, host = "0.0.0.0", module = Application::module)
        .start(wait = true)
}

fun Application.module(
    gitHubClient: GitHubClient = GitHubClient(gitHubApolloClient(System.getenv("GITHUB_TOKEN"))),
    refreshInterval: Duration = 15.minutes,
) {
    val prs = MutableStateFlow<List<PullRequest>>(emptyList())

    install(Krpc)
    launch {
        while (isActive) {
            try {
                prs.value = gitHubClient.getOpenPullRequests()
            } catch (e: ApolloException) {
                log.error("Couldn't fetch the open pull requests, keeping the last list", e)
            }
            delay(refreshInterval)
        }
    }
    routing {
        rpc("/rpc") {
            rpcConfig {
                serialization { json() }
            }
            registerService<GitHubService> { GitHubServiceImpl(prs) }
        }
    }
}
