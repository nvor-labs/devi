package org.vorkinn.devi

import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import java.net.Socket
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.vorkinn.devi.github.GitHubClient
import org.vorkinn.devi.github.gitHubApolloClient
import org.vorkinn.devi.releases.unreachableReleases

/** Requests to /rpc which must be turned away. ApplicationTest covers one which is let in. */
class AuthenticationTest {

    private val identityProvider = TestIdentityProvider()

    @AfterTest fun tearDown() = identityProvider.close()

    @Test fun `no token is rejected`() = assertRejected(token = null)

    @Test
    fun `a token for another client is rejected`() = assertRejected(identityProvider.token(audience = "another-client"))

    @Test
    fun `a token from another issuer is rejected`() =
        assertRejected(identityProvider.token(issuer = "https://id.example.com"))

    @Test
    fun `an expired token is rejected`() =
        assertRejected(identityProvider.token(expiresAt = Instant.now().minusSeconds(60)))

    @Test
    fun `a token signed with another key is rejected`() =
        assertRejected(identityProvider.token(signingKeys = rsaKeyPair()))

    private fun assertRejected(token: String?) {
        // A real server and socket, as Ktor's client refuses to send the headers of a WebSocket handshake itself.
        val server =
            embeddedServer(Netty, port = 0, host = "127.0.0.1") {
                    module(
                        GitHubClient(gitHubApolloClient("test-token", "http://127.0.0.1:1")),
                        unreachableReleases(),
                        oidcIssuer = identityProvider.issuer,
                        oidcClientId = CLIENT_ID,
                    )
                }
                .start()
        try {
            val port = runBlocking { server.engine.resolvedConnectors().first().port }

            assertEquals("HTTP/1.1 401 Unauthorized", handshake(port, token))
        } finally {
            server.stop()
        }
    }

    /** Opens a WebSocket to /rpc as the RPC client would, and returns the status line of the answer. */
    @Suppress("StringShouldBeRawString") // HTTP needs \r\n, which a raw string can't spell.
    private fun handshake(port: Int, token: String?): String =
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 10_000
            val authorization = token?.let { "Authorization: Bearer $it\r\n" }.orEmpty()
            socket
                .getOutputStream()
                .write(
                    ("GET /rpc HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: Upgrade\r\nUpgrade: websocket\r\n" +
                            "Sec-WebSocket-Version: 13\r\n" +
                            "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n$authorization\r\n")
                        .toByteArray()
                )
            socket.getInputStream().bufferedReader().readLine()
        }
}
