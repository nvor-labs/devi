package org.vorkinn.devi

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.rpc.krpc.ktor.client.installKrpc
import kotlinx.rpc.krpc.ktor.client.rpc
import kotlinx.rpc.krpc.serialization.json.json
import kotlinx.rpc.withService
import org.vorkinn.devi.github.GitHubService
import kotlin.test.*
import kotlin.time.Duration.Companion.seconds

class ApplicationTest {

    @Test
    fun testRoot() = testApplication {
        application {
            module()
        }
        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("Hello, Ktor!", response.bodyAsText())
    }

    @Test
    fun `GitHub service is reachable over RPC and starts without pull requests`() = testApplication {
        application {
            module()
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }.rpc("/rpc")
        val pullRequests = withTimeout(10.seconds) {
            rpcClient.withService<GitHubService>().pullRequests().first()
        }
        assertEquals(emptyList(), pullRequests)
    }
}
