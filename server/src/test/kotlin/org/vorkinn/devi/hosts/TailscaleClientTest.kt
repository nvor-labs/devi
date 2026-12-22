package org.vorkinn.devi.hosts

import com.apollographql.mockserver.MockRequest
import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.awaitRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import org.vorkinn.devi.github.enqueueJson

class TailscaleClientTest {

    private val tailscale = MockServer()
    private var now = Instant.parse("2026-01-02T03:00:00Z")

    @AfterTest fun tearDown() = tailscale.close()

    @AfterTest fun closeServer() = tailscale.close()

    @Test
    fun `signs in as the OAuth client and lists the tailnet's hosts`() = runBlocking {
        enqueueToken("first-token")
        enqueueDevices(tailscaleDeviceJson("nikolai-server"), tailscaleDeviceJson("phone", os = "android"))

        val hosts = client().use { it.hosts() }

        assertEquals(listOf(host("nikolai-server")), hosts)
        val signIn = tailscale.awaitRequest()
        assertEquals("POST /api/v2/oauth/token", "${signIn.method} ${signIn.path}")
        assertEquals(
            setOf("grant_type=client_credentials", "client_id=test-id", "client_secret=test-secret"),
            signIn.body.utf8().split("&").toSet(),
        )
        val list = tailscale.awaitRequest()
        assertEquals("GET /api/v2/tailnet/-/devices", "${list.method} ${list.path}")
        assertEquals("Bearer first-token", list.authorization)
    }

    @Test
    fun `a token is reused until it is about to expire`() = runBlocking {
        enqueueToken("first-token")
        repeat(2) { enqueueDevices() }
        enqueueToken("second-token")
        enqueueDevices()

        client().use { client ->
            client.hosts()
            now += 45.minutes
            client.hosts()
            now += 14.minutes
            client.hosts()
        }

        val lists = List(5) { tailscale.awaitRequest() }.filter { it.path == "/api/v2/tailnet/-/devices" }
        assertEquals(
            listOf("Bearer first-token", "Bearer first-token", "Bearer second-token"),
            lists.map { it.authorization },
        )
    }

    @Test
    fun `says that Tailscale refused, without what it answered`() = runBlocking {
        val refusal = MockResponse.Builder().statusCode(401).body("""{"message":"secret-in-the-answer"}""").build()
        tailscale.enqueue(refusal)

        val error = assertFailsWith<IllegalStateException> { client().use { it.hosts() } }

        assertEquals("Tailscale answered /api/v2/oauth/token with 401", error.message)
    }

    @Test
    fun `an answer which can't be read isn't quoted either, as it may hold a token`() = runBlocking {
        tailscale.enqueueJson("""{ "access_token": "secret-in-the-answer" }""")

        val error = assertFailsWith<IllegalStateException> { client().use { it.hosts() } }

        assertFalse("secret-in-the-answer" in error.stackTraceToString())
    }

    @Test
    fun `an answer which never ends times out`() {
        runBlocking {
            // Without a length or an end to its body, the client keeps waiting for the rest.
            tailscale.enqueue(MockResponse.Builder().statusCode(200).build())

            assertFailsWith<java.io.IOException> { client(timeout = 500.milliseconds).use { it.hosts() } }
        }
    }

    @Test
    fun `is off without the ID of an OAuth client, as when running locally`() {
        assertNull(tailscaleClient(emptyMap()))
        assertNull(tailscaleClient(mapOf("TAILSCALE_CLIENT_ID" to "", "TAILSCALE_CLIENT_SECRET" to "")))
        assertNotNull(tailscaleClient(mapOf("TAILSCALE_CLIENT_ID" to "id", "TAILSCALE_CLIENT_SECRET" to "secret")))
            .close()
    }

    private suspend fun client(timeout: Duration = 10.seconds): TailscaleClient {
        val clock =
            object : Clock {
                override fun now() = this@TailscaleClientTest.now
            }
        return TailscaleClient("test-id", "test-secret", tailscale.url().removeSuffix("/"), clock, timeout)
    }

    private fun enqueueToken(token: String) =
        tailscale.enqueueJson(
            """{ "access_token": "$token", "token_type": "Bearer", "expires_in": 3600, "scope": "devices:core:read" }"""
        )

    private fun enqueueDevices(vararg devices: String) =
        tailscale.enqueueJson("""{ "devices": [${devices.joinToString()}] }""")

    private val MockRequest.authorization
        get() = headers.entries.single { it.key.equals("Authorization", ignoreCase = true) }.value
}
