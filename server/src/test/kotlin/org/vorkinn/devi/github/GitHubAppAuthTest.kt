package org.vorkinn.devi.github

import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.mockserver.MockRequest
import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.awaitRequest
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

class GitHubAppAuthTest {

    private val mockServer = MockServer()
    private val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private var now = Instant.parse("2026-01-02T03:00:00Z")

    @AfterTest fun closeServer() = mockServer.close()

    @Test
    fun `requests carry a token of the app's installation on the organization`() = runTest {
        enqueueToken("installation-token", expiresAt = "2026-01-02T04:00:00Z")
        mockServer.enqueueSearchResult(pullRequestJson(number = 1))

        val prs = gitHubClient().use { GitHubClient(it).getOpenPullRequests() }

        assertEquals(listOf(1), prs.map { it.number })
        val installation = mockServer.awaitRequest()
        assertEquals("GET /orgs/nvor-labs/installation", "${installation.method} ${installation.path}")
        val token = mockServer.awaitRequest()
        assertEquals("POST /app/installations/42/access_tokens", "${token.method} ${token.path}")
        assertEquals("Bearer installation-token", mockServer.awaitRequest().authorization)
    }

    @Test
    fun `the app identifies itself with a short-lived JWT signed with its key`() = runTest {
        enqueueToken("installation-token", expiresAt = "2026-01-02T04:00:00Z")
        mockServer.enqueueSearchResult("")

        gitHubClient().use { GitHubClient(it).getOpenPullRequests() }

        val (header, payload, signature) = mockServer.awaitRequest().authorization.removePrefix("Bearer ").split(".")
        val validSignature =
            Signature.getInstance("SHA256withRSA").run {
                initVerify(keyPair.public)
                update("$header.$payload".toByteArray())
                verify(Base64.getUrlDecoder().decode(signature))
            }
        assertTrue(validSignature)
        assertEquals("RS256", decodeJson(header).getValue("alg").jsonPrimitive.content)
        val claims = decodeJson(payload)
        assertEquals("test-client-id", claims.getValue("iss").jsonPrimitive.content)
        // GitHub recommends a minute in the past, for clock drift, and refuses more than 10 minutes into the future.
        assertEquals(now.epochSeconds - 60, claims.getValue("iat").jsonPrimitive.long)
        assertTrue(claims.getValue("exp").jsonPrimitive.long in now.epochSeconds + 1..now.epochSeconds + 600)
    }

    @Test
    fun `a token is reused until it is about to expire`() = runTest {
        enqueueToken("first-token", expiresAt = "2026-01-02T04:00:00Z")
        repeat(2) { mockServer.enqueueSearchResult("") }
        enqueueToken("second-token", expiresAt = "2026-01-02T05:00:00Z")
        mockServer.enqueueSearchResult("")

        gitHubClient().use { apolloClient ->
            val client = GitHubClient(apolloClient)
            client.getOpenPullRequests()
            now += 45.minutes
            client.getOpenPullRequests()
            now += 14.minutes
            client.getOpenPullRequests()
        }

        val searches = List(7) { mockServer.awaitRequest() }.filter { it.path == "/graphql" }
        assertEquals(
            listOf("Bearer first-token", "Bearer first-token", "Bearer second-token"),
            searches.map { it.authorization },
        )
    }

    @Test
    fun `a refused sign-in throws like any other failed request`() = runTest {
        mockServer.enqueue(MockResponse.Builder().statusCode(401).body("{}").build())
        val error =
            assertFailsWith<ApolloHttpException> {
                gitHubClient().use { GitHubClient(it).getOpenPullRequests() }
            }
        assertEquals(401, error.statusCode)
    }

    @Test
    fun `a sign-in whose response never ends times out`() = runTest {
        // Without a length or an end to its body, the client keeps waiting for the rest.
        mockServer.enqueue(MockResponse.Builder().statusCode(200).build())
        assertFailsWith<ApolloNetworkException> {
            gitHubClient(timeout = 500.milliseconds).use { GitHubClient(it).getOpenPullRequests() }
        }
    }

    private suspend fun gitHubClient(timeout: Duration = 10.seconds) =
        mockServer.url().removeSuffix("/").let { url ->
            val clock =
                object : Clock {
                    override fun now() = this@GitHubAppAuthTest.now
                }
            gitHubApolloClient(GitHubAppAuth("test-client-id", privateKeyBase64(), url, clock, timeout), "$url/graphql")
        }

    private fun enqueueToken(token: String, expiresAt: String) {
        mockServer.enqueueJson("""{ "id": 42, "app_id": 1 }""")
        mockServer.enqueueJson("""{ "token": "$token", "expires_at": "$expiresAt", "permissions": {} }""")
    }

    /** The key as GitHub's .pem file holds it (PKCS #1), which is what follows Java's 26-byte PKCS #8 header. */
    @Suppress("StringShouldBeRawString") // The newlines of a .pem file.
    private fun privateKeyBase64(): String {
        val der = keyPair.private.encoded.drop(26).toByteArray()
        val body = Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(der)
        val pem = "-----BEGIN RSA PRIVATE KEY-----\n$body\n-----END RSA PRIVATE KEY-----\n"
        return Base64.getEncoder().encodeToString(pem.toByteArray())
    }

    private val MockRequest.authorization
        get() = checkNotNull(header("Authorization"))

    private fun decodeJson(part: String) =
        Json.parseToJsonElement(Base64.getUrlDecoder().decode(part).decodeToString()).jsonObject
}
