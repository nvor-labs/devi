package org.vorkinn.devi

import io.ktor.client.HttpClient
import kotlinx.rpc.krpc.ktor.client.installKrpc
import kotlinx.rpc.krpc.ktor.client.rpc
import kotlinx.rpc.krpc.serialization.json.json
import kotlinx.rpc.withService
import org.vorkinn.devi.github.GitHubService

class DeviClient(url: String = "wss://nikolai-server.tail7c722e.ts.net/rpc") {

    val httpClient = HttpClient {
        installKrpc {
            serialization { json() }
        }
    }

    val gitHub = httpClient
        .rpc(url)
        .withService<GitHubService>()
}