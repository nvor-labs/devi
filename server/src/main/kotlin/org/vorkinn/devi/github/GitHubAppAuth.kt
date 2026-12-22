package org.vorkinn.devi.github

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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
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
    apiUrl: String = "https://api.github.com",
    private val clock: Clock = Clock.System,
    timeout: Duration = 30.seconds,
) : GitHubAuth {

    private val privateKey = parsePrivateKey(privateKeyBase64)
    private val app = GitHubRestClient({ createJwt() }, apiUrl, timeout)
    private val mutex = Mutex()
    private var token: InstallationToken? = null

    override suspend fun token(): String = mutex.withLock {
        val current = token?.takeIf { clock.now() < it.expiresAt - 5.minutes } ?: createToken().also { token = it }
        current.token
    }

    private suspend fun createToken(): InstallationToken {
        val installation = app.get<Installation>("/orgs/nvor-labs/installation")
        return app.postForAnswer("/app/installations/${installation.id}/access_tokens")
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
