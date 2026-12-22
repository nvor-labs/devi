package org.vorkinn.devi

import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import kotlinx.rpc.krpc.ktor.client.installKrpc
import kotlinx.rpc.krpc.ktor.client.rpc
import kotlinx.rpc.krpc.serialization.json.json
import kotlinx.rpc.withService
import org.vorkinn.devi.github.GitHubService

class DeviClient(
    accessToken: String? = null,
    url: String = "wss://nikolai-server.tail7c722e.ts.net/rpc",
) {

    val httpClient = HttpClient {
        installKrpc {
            serialization { json() }
        }
    }

    val gitHub = httpClient
        .rpc(url) { accessToken?.let { bearerAuth(it) } }
        .withService<GitHubService>()
}