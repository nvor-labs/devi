package org.vorkinn.devi.notifications

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SendersTest {

    private val sonarr = "sonarr-token-0123456789"
    private val beszel = "beszel-token-0123456789=="
    private val senders = Senders.parse("sonarr=$sonarr, beszel=$beszel\n")

    private fun basic(user: String, password: String) =
        "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray())

    @Test
    fun `a sender is let in with its own token`() {
        assertTrue(senders.allows("sonarr", "Bearer $sonarr"))
        assertTrue(senders.allows("beszel", "Bearer $beszel"))
    }

    @Test fun `another sender's token is refused`() = assertFalse(senders.allows("sonarr", "Bearer $beszel"))

    @Test fun `an unknown sender is refused`() = assertFalse(senders.allows("radarr", "Bearer $sonarr"))

    @Test
    fun `no token, or something else than one, is refused`() {
        listOf(null, "", "Bearer", "Bearer ", sonarr, "Basic $sonarr", "Basic ???").forEach {
            assertFalse(senders.allows("sonarr", it), "Let in with $it")
        }
    }

    @Test
    fun `the token can be a password, whoever the user is`() {
        assertTrue(senders.allows("sonarr", basic("", sonarr)))
        assertTrue(senders.allows("sonarr", basic("sonarr", sonarr)))
        assertFalse(senders.allows("sonarr", basic(sonarr, "")))
    }

    @Test fun `the scheme's case doesn't matter`() = assertTrue(senders.allows("sonarr", "bearer $sonarr"))

    @Test
    fun `a list which can't be right is refused, without repeating the token`() {
        listOf("sonarr", "sonarr=", "sonarr=abc123", "=$sonarr", "a/b=$sonarr", "a=$sonarr,a=$beszel", " ").forEach {
            val error = assertFailsWith<IllegalArgumentException>("Took $it") { Senders.parse(it) }
            assertFalse(sonarr in error.message.orEmpty() || "abc123" in error.message.orEmpty())
        }
    }
}
