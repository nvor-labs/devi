package org.vorkinn.devi.github

import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.exception.ApolloHttpException
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.network.http.HttpInterceptor
import com.apollographql.apollo.network.http.HttpInterceptorChain
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest as JavaHttpRequest
import java.net.http.HttpResponse as JavaHttpResponse
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.future.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Signs requests in to GitHub as a GitHub App's installation on the nvor-labs organization, with tokens that last an
 * hour and are replaced shortly before they expire.
 *
 * @param privateKeyBase64 the .pem file GitHub generates for the App, base64-encoded
 */
class GitHubAppAuth(
    private val clientId: String,
    privateKeyBase64: String,
    private val apiUrl: String = "https://api.github.com",
    private val clock: Clock = Clock.System,
    private val timeout: Duration = 30.seconds,
) : HttpInterceptor {

    private val privateKey = parsePrivateKey(privateKeyBase64)
    private val httpClient = HttpClient.newHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var token: InstallationToken? = null

    override suspend fun intercept(request: HttpRequest, chain: HttpInterceptorChain): HttpResponse =
        chain.proceed(request.newBuilder().addHeader("Authorization", "Bearer ${currentToken()}").build())

    private suspend fun currentToken(): String = mutex.withLock {
        val current = token?.takeIf { clock.now() < it.expiresAt - 5.minutes } ?: createToken().also { token = it }
        current.token
    }

    private suspend fun createToken(): InstallationToken {
        val installation = send<Installation>("GET", "/orgs/nvor-labs/installation")
        return send("POST", "/app/installations/${installation.id}/access_tokens")
    }

    /** Throws only [com.apollographql.apollo.exception.ApolloException]s, like the request that needs the token. */
    @Suppress("ThrowsCount") // One for each way the call fails.
    private suspend inline fun <reified T> send(method: String, path: String): T {
        val request =
            JavaHttpRequest.newBuilder(URI("$apiUrl$path"))
                .method(method, JavaHttpRequest.BodyPublishers.noBody())
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer ${createJwt()}")
                .build()
        try {
            // Not the request's own timeout, which stops counting once the headers arrive and so misses a stalled body.
            val response =
                withTimeoutOrNull(timeout) {
                    httpClient.sendAsync(request, JavaHttpResponse.BodyHandlers.ofString()).await()
                } ?: throw ApolloNetworkException("Signing in as the GitHub App timed out: $method $path")
            if (response.statusCode() !in HttpURLConnection.HTTP_OK..<HttpURLConnection.HTTP_MULT_CHOICE) {
                throw ApolloHttpException(
                    statusCode = response.statusCode(),
                    headers = emptyList(),
                    body = null,
                    message = "Signing in as the GitHub App failed: $method $path returned ${response.statusCode()}",
                )
            }
            return json.decodeFromString(response.body())
        } catch (e: IOException) {
            throw ApolloNetworkException("Signing in as the GitHub App failed: $method $path", e)
        } catch (ignored: SerializationException) {
            // Without the cause, whose message quotes the response and so could put a token in the log.
            throw ApolloNetworkException("Signing in as the GitHub App failed: unexpected response to $method $path")
        }
    }

    private fun createJwt(): String {
        val now = clock.now()
        val header = buildJsonObject {
            put("alg", "RS256")
            put("typ", "JWT")
        }
        val claims = buildJsonObject {
            put("iss", clientId)
            // A minute ago, in case this clock runs ahead of GitHub's. GitHub allows at most 10 minutes from now.
            put("iat", (now - 1.minutes).epochSeconds)
            put("exp", (now + 5.minutes).epochSeconds)
        }
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val content = listOf(header, claims).joinToString(".") { encoder.encodeToString("$it".toByteArray()) }
        val signature =
            Signature.getInstance("SHA256withRSA").run {
                initSign(privateKey)
                update(content.toByteArray())
                sign()
            }
        return "$content.${encoder.encodeToString(signature)}"
    }
}

@Serializable private class Installation(val id: Long)

@Serializable private class InstallationToken(val token: String, @SerialName("expires_at") val expiresAt: Instant)

private const val PEM_HEADER = "-----BEGIN RSA PRIVATE KEY-----"
private const val PEM_FOOTER = "-----END RSA PRIVATE KEY-----"

private fun parsePrivateKey(base64: String): PrivateKey {
    val pem = Base64.getDecoder().decode(base64.trim()).decodeToString().trim()
    require(pem.startsWith(PEM_HEADER)) { "The GitHub App's private key isn't a base64-encoded .pem file from GitHub" }
    val key = Base64.getMimeDecoder().decode(pem.removePrefix(PEM_HEADER).removeSuffix(PEM_FOOTER))
    return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(toPkcs8(key)))
}

/** GitHub's keys are in PKCS #1 and Java only reads PKCS #8, which is the same key behind a header naming RSA. */
private fun toPkcs8(pkcs1: ByteArray): ByteArray {
    val version = byteArrayOf(0x02, 0x01, 0x00)
    val rsaAlgorithm = Base64.getDecoder().decode("MA0GCSqGSIb3DQEBAQUA")
    return der(tag = 0x30, version + rsaAlgorithm + der(tag = 0x04, pkcs1))
}

/** Every value here is a few hundred bytes or more, so the length always takes the four-byte long form. */
private fun der(tag: Int, content: ByteArray): ByteArray =
    byteArrayOf(tag.toByte(), 0x84.toByte()) +
        ByteBuffer.allocate(Int.SIZE_BYTES).putInt(content.size).array() +
        content
