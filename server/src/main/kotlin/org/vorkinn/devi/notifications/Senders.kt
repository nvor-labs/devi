package org.vorkinn.devi.notifications

import java.security.MessageDigest
import java.util.Base64

/** What ntfy allows as a topic, which some apps check. */
private val NAME = Regex("[A-Za-z0-9_-]{1,64}")

private const val MIN_TOKEN_LENGTH = 16

/** The apps which may send notifications, each with a token of its own. */
class Senders private constructor(private val tokens: Map<String, String>) {

    /** @param authorization the header: the token as a bearer token, or as the password of any user */
    fun allows(sender: String, authorization: String?): Boolean {
        val expected = tokens[sender]
        val token = authorization?.let(::token)
        // Takes the same time wherever the two differ.
        return expected != null && token != null && MessageDigest.isEqual(expected.toByteArray(), token.toByteArray())
    }

    private fun token(authorization: String): String? {
        val credentials = authorization.substringAfter(' ', "").trim()
        return when (authorization.substringBefore(' ').lowercase()) {
            "bearer" -> credentials
            "basic" -> decoded(credentials)?.substringAfter(':', "")
            else -> null
        }
    }

    private fun decoded(credentials: String) =
        try {
            Base64.getDecoder().decode(credentials).decodeToString()
        } catch (ignored: IllegalArgumentException) {
            null
        }

    companion object {
        /** Reads `backup=<token>,sonarr=<token>`. The errors never repeat a token, as they end up in the log. */
        fun parse(list: String): Senders {
            val senders = list.split(',').map { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
            senders.forEachIndexed { index, (name, token) ->
                // Without a name it may be the token which is there.
                require(token.isNotEmpty() && NAME.matches(name)) { "Sender ${index + 1} isn't of the form name=token" }
                require(token.length >= MIN_TOKEN_LENGTH) { "The token of $name is too short" }
            }
            val tokens = senders.toMap()
            require(tokens.size == senders.size) { "There are two senders with the same name" }
            return Senders(tokens)
        }
    }
}
