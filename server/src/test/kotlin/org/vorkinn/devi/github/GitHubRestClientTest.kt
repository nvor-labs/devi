package org.vorkinn.devi.github

import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.awaitRequest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** In real time, as a test's skipped time would time out each request at once. */
class GitHubRestClientTest {

    @Serializable private class Answer(val id: Long)

    private val mockServer = MockServer()

    @AfterTest fun closeServer() = mockServer.close()

    @Test
    fun `a request carries the token and gives the answer`() = runBlocking {
        mockServer.enqueueJson("""{ "id": 42, "other": true }""")

        val answer = client().get<Answer>("/repos/nvor-labs/devi")

        assertEquals(42, answer.id)
        val request = mockServer.awaitRequest()
        assertEquals("GET /repos/nvor-labs/devi", "${request.method} ${request.path}")
        assertEquals("Bearer test-token", request.header("Authorization"))
    }

    @Test
    fun `without a token it isn't signed in`() = runBlocking {
        mockServer.enqueueJson("""{ "id": 42 }""")

        client(token = null).get<Answer>("/")

        assertEquals(null, mockServer.awaitRequest().header("Authorization"))
    }

    @Test
    fun `a write sends its body as JSON`() = runBlocking {
        mockServer.enqueue(MockResponse.Builder().statusCode(204).build())

        client().post("/dispatches", buildJsonObject { put("ref", "main") })

        val request = mockServer.awaitRequest()
        assertEquals("POST /dispatches", "${request.method} ${request.path}")
        assertEquals("application/json", request.header("Content-Type"))
        assertEquals("""{"ref":"main"}""", request.body.utf8())
    }

    @Test
    fun `a refusal says why in GitHub's words`() = runBlocking {
        mockServer.enqueue(MockResponse.Builder().statusCode(403).body("""{ "message": "Not allowed" }""").build())

        val error = assertFailsWith<ApolloHttpException> { client().post("/dispatches") }

        assertEquals(403, error.statusCode)
        assertEquals("GitHub answered POST /dispatches with 403: Not allowed", error.message)
    }

    @Test
    fun `a refusal in no words still says which`() = runBlocking {
        mockServer.enqueue(MockResponse.Builder().statusCode(502).body("<html>").build())

        val error = assertFailsWith<ApolloHttpException> { client().get<Answer>("/") }

        assertEquals("GitHub answered GET / with 502", error.message)
    }

    @Test
    fun `an unexpected answer isn't quoted, as it can hold a token`() = runBlocking {
        mockServer.enqueueJson("""{ "token": "secret" }""")

        val error = assertFailsWith<ApolloNetworkException> { client().get<Answer>("/") }

        assertFalse("secret" in error.stackTraceToString())
    }

    @Test
    fun `an answer which never ends times out`() = runBlocking {
        // Without a length or an end to its body, the client keeps waiting for the rest.
        mockServer.enqueue(MockResponse.Builder().statusCode(200).build())

        val error = assertFailsWith<ApolloNetworkException> { client(timeout = 500.milliseconds).get<Answer>("/") }

        assertEquals("GitHub didn't answer GET / in time", error.message)
    }

    @Test
    fun `no connection is a network error`() = runBlocking {
        val error =
            assertFailsWith<ApolloNetworkException> {
                GitHubRestClient({ "test-token" }, "http://127.0.0.1:1").get<Answer>("/")
            }

        assertEquals("GitHub couldn't be reached for GET /", error.message)
    }

    private suspend fun client(token: String? = "test-token", timeout: Duration = 10.seconds) =
        GitHubRestClient({ token }, mockServer.url().removeSuffix("/"), timeout)
}
