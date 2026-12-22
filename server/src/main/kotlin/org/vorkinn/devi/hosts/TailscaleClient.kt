package org.vorkinn.devi.hosts

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private val tokenJson = Json { ignoreUnknownKeys = true }

/**
 * Reads the tailnet's machines from Tailscale's API, as an OAuth client with the scope `devices:core:read`. Its tokens
 * last an hour and are replaced shortly before they expire.
 */
class TailscaleClient(
    private val clientId: String,
    private val clientSecret: String,
    private val url: String = "https://api.tailscale.com",
    private val clock: Clock = Clock.System,
    timeout: Duration = 30.seconds,
) : AutoCloseable {

    private val httpClient =
        HttpClient(CIO) {
            install(HttpTimeout) { requestTimeoutMillis = timeout.inWholeMilliseconds }
        }
    private val mutex = Mutex()
    private var token: Token? = null

    /** The Pis and servers on the tailnet. */
    suspend fun hosts(): List<Host> {
        val bearer = currentToken()
        return httpClient.get("$url/api/v2/tailnet/-/devices") { bearerAuth(bearer) }.read(::parseHosts)
    }

    override fun close() = httpClient.close()

    private suspend fun currentToken(): String = mutex.withLock {
        val current = token?.takeIf { clock.now() < it.expiresAt - 5.minutes } ?: createToken().also { token = it }
        current.value
    }

    private suspend fun createToken(): Token {
        val askedAt = clock.now()
        val form = parameters {
            append("grant_type", "client_credentials")
            append("client_id", clientId)
            append("client_secret", clientSecret)
        }
        return httpClient.submitForm("$url/api/v2/oauth/token", form).read {
            val answer = tokenJson.decodeFromString<TokenAnswer>(it)
            Token(answer.accessToken, askedAt + answer.expiresIn.seconds)
        }
    }

    /** What [parse] makes of the answer. Whatever goes wrong, the error doesn't quote it, as it can hold a token. */
    private suspend fun <T> HttpResponse.read(parse: (String) -> T): T {
        val path = request.url.encodedPath
        check(status.isSuccess()) { "Tailscale answered $path with ${status.value}" }
        val body = bodyAsText()
        return try {
            parse(body)
        } catch (ignored: SerializationException) {
            // Without the cause, whose message quotes the answer.
            error("Tailscale's answer to $path isn't what was expected")
        }
    }
}

private class Token(val value: String, val expiresAt: Instant)

@Serializable
private class TokenAnswer(
    @SerialName("access_token") val accessToken: String,
    /** In seconds. */
    @SerialName("expires_in") val expiresIn: Long,
)

/** Signs in as the OAuth client in [env]. Null without one, as when running locally. */
fun tailscaleClient(env: Map<String, String>): TailscaleClient? =
    env["TAILSCALE_CLIENT_ID"]
        ?.takeIf { it.isNotBlank() }
        ?.let { TailscaleClient(it, env["TAILSCALE_CLIENT_SECRET"].orEmpty()) }
