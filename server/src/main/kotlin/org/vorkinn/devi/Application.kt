package org.vorkinn.devi

import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.rpc.krpc.ktor.server.Krpc
import kotlinx.rpc.krpc.ktor.server.rpc
import kotlinx.rpc.krpc.serialization.json.json
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.GitHubServiceImpl
import org.vorkinn.devi.github.PullRequest


fun main() {
    embeddedServer(Netty, port = 8080, host = "0.0.0.0", module = Application::module)
        .start(wait = true)
}

fun Application.module() {
    val prs = MutableStateFlow<List<PullRequest>>(emptyList())

    install(Krpc)
    routing {
        get("/") {
            call.respondText(sayHello("Ktor"))
        }
        rpc("/rpc") {
            rpcConfig {
                serialization { json() }
            }
            registerService<GitHubService> { GitHubServiceImpl(prs) }
        }
    }
}
