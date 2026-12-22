package org.vorkinn.devi.github

import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.serializer

/**
 * For what GitHub's GraphQL API doesn't have. Throws only [com.apollographql.apollo.exception.ApolloException]s, so
 * that a failure is the same whichever of the two it's from. Nothing is sent twice.
 */
class GitHubRestClient(
    private val auth: GitHubAuth,
    private val apiUrl: String = "https://api.github.com",
    private val timeout: Duration = 30.seconds,
) {
    private val httpClient = HttpClient.newHttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    suspend inline fun <reified T> get(path: String): T = get(path, serializer<T>())

    suspend fun <T> get(path: String, answer: DeserializationStrategy<T>): T = decode("GET", path, null, answer)

    suspend inline fun <reified T> postForAnswer(path: String): T = postForAnswer(path, serializer<T>())

    suspend fun <T> postForAnswer(path: String, answer: DeserializationStrategy<T>): T =
        decode("POST", path, null, answer)

    suspend fun post(path: String, body: JsonObject? = null) {
        send("POST", path, body)
    }

    private suspend fun <T> decode(
        method: String,
        path: String,
        body: JsonObject?,
        answer: DeserializationStrategy<T>,
    ): T {
        val text = send(method, path, body)
        return try {
            json.decodeFromString(answer, text)
        } catch (ignored: SerializationException) {
            // Without the cause, whose message quotes the answer and so could put a token in the log.
            throw ApolloNetworkException("GitHub's answer to $method $path isn't what was expected")
        }
    }

    private suspend fun send(method: String, path: String, body: JsonObject?): String {
        val response = exchange(method, path, body)
        if (response.statusCode() !in HttpURLConnection.HTTP_OK..<HttpURLConnection.HTTP_MULT_CHOICE) {
            val reason = reason(response.body())?.let { ": $it" }.orEmpty()
            throw ApolloHttpException(
                statusCode = response.statusCode(),
                headers = emptyList(),
                body = null,
                message = "GitHub answered $method $path with ${response.statusCode()}$reason",
            )
        }
        return response.body()
    }

    private suspend fun exchange(method: String, path: String, body: JsonObject?): HttpResponse<String> {
        val request = HttpRequest.newBuilder(URI("$apiUrl$path")).header("Accept", "application/vnd.github+json")
        auth.token()?.let { request.header("Authorization", "Bearer $it") }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody())
        } else {
            request.method(method, HttpRequest.BodyPublishers.ofString("$body"))
            request.header("Content-Type", "application/json")
        }
        return try {
            // Not the request's own timeout, which stops counting once the headers arrive and so misses a stalled body.
            withTimeoutOrNull(timeout) {
                httpClient.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString()).await()
            }
        } catch (e: IOException) {
            throw ApolloNetworkException("GitHub couldn't be reached for $method $path", e)
        } ?: throw ApolloNetworkException("GitHub didn't answer $method $path in time")
    }

    /** What GitHub says of a request it refused, if anything. */
    private fun reason(body: String): String? =
        try {
            json.decodeFromString<Refusal>(body).message
        } catch (ignored: SerializationException) {
            null
        }

    @Serializable private class Refusal(val message: String)
}
