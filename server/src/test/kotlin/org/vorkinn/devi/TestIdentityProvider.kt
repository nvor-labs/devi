package org.vorkinn.devi

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.sun.net.httpserver.HttpServer
import java.math.BigInteger
import java.net.InetSocketAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.time.Instant
import java.util.Base64

const val CLIENT_ID = "devi-test-client"

/** Stands in for Pocket ID: publishes a signing key at the usual JWKS path and signs tokens with it. */
class TestIdentityProvider : AutoCloseable {

    private val keys = rsaKeyPair()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    val issuer = "http://127.0.0.1:${server.address.port}"

    init {
        val key = keys.public as RSAPublicKey
        val jwks =
            """{"keys":[{"kid":"$KEY_ID","kty":"RSA","alg":"RS256","use":"sig",""" +
                """"n":"${key.modulus.base64Url()}","e":"${key.publicExponent.base64Url()}"}]}"""
        server.createContext("/.well-known/jwks.json") { exchange ->
            val body = jwks.toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
    }

    fun token(
        issuer: String = this.issuer,
        audience: String = CLIENT_ID,
        expiresAt: Instant = Instant.now().plusSeconds(300),
        signingKeys: KeyPair = keys,
    ): String =
        JWT.create()
            .withKeyId(KEY_ID)
            .withIssuer(issuer)
            .withAudience(audience)
            .withSubject("test-user")
            .withExpiresAt(expiresAt)
            .sign(Algorithm.RSA256(null, signingKeys.private as RSAPrivateKey))

    override fun close() = server.stop(0)

    private fun BigInteger.base64Url(): String {
        // BigInteger adds a zero byte to keep the number positive, which a JWK leaves out.
        val bytes = toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private companion object {
        const val KEY_ID = "test-key"
    }
}

fun rsaKeyPair(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
