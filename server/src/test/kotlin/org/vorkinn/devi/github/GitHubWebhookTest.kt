package org.vorkinn.devi.github

import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class GitHubWebhookTest {

    private val devi = """"repository": { "name": "devi", "owner": { "login": "nvor-labs" } }"""

    private fun one(number: Int) = Change.One("nvor-labs", "devi", number)

    @Test
    fun `a pull request event names its pull request`() =
        assertChanges("""{ "action": "edited", "pull_request": { "number": 7 }, $devi }""", one(7))

    @Test
    fun `a comment on a pull request names it`() =
        assertChanges("""{ "issue": { "number": 7, "pull_request": {} }, $devi }""", one(7))

    @Test fun `a comment on an issue changes nothing`() = assertChanges("""{ "issue": { "number": 7 }, $devi }""")

    @Test
    fun `a check run names its pull requests`() =
        assertChanges(
            """{ "check_run": { "pull_requests": [ { "number": 7 }, { "number": 8 } ] }, $devi }""",
            one(7),
            one(8),
        )

    @Test
    fun `a check suite names its pull requests`() =
        assertChanges("""{ "check_suite": { "pull_requests": [ { "number": 7 } ] }, $devi }""", one(7))

    @Test
    fun `a check without pull requests, as from a fork, changes the whole list`() =
        assertChanges("""{ "check_run": { "pull_requests": [] }, $devi }""", Change.All)

    @Test fun `a push changes the whole list`() = assertChanges("""{ "ref": "refs/heads/main", $devi }""", Change.All)

    @Test
    fun `an event without a repository changes the whole list`() =
        assertChanges("""{ "action": "added", "installation": { "id": 1 } }""", Change.All)

    @Test
    fun `another owner's repository changes nothing`() =
        assertChanges(
            """{ "pull_request": { "number": 7 }, "repository": { "name": "devi", "owner": { "login": "someone" } } }"""
        )

    @Test
    fun `a delivery without a signature is refused`() =
        assertRefused(HttpStatusCode.Unauthorized, "{}", signature = null)

    @Test
    fun `a delivery signed with another secret is refused`() =
        assertRefused(HttpStatusCode.Unauthorized, "{}", sign("{}", "another secret"))

    @Test
    fun `a delivery whose body was changed is refused`() =
        assertRefused(HttpStatusCode.Unauthorized, """{ "ref": "other" }""", sign("""{ "ref": "main" }"""))

    @Test
    fun `a signed delivery that is not a JSON object is refused`() =
        assertRefused(HttpStatusCode.BadRequest, "not JSON", sign("not JSON"))

    @Test
    fun `an oversized delivery is refused`() {
        val body = " ".repeat(25 * 1024 * 1024 + 1)
        assertRefused(HttpStatusCode.PayloadTooLarge, body, sign(body))
    }

    private fun assertChanges(body: String, vararg expected: Change) {
        val (status, changes) = deliver(body, sign(body))

        assertEquals(HttpStatusCode.Accepted, status)
        assertEquals(expected.toList(), changes)
    }

    private fun assertRefused(expected: HttpStatusCode, body: String, signature: String?) {
        val (status, changes) = deliver(body, signature)

        assertEquals(expected, status)
        assertEquals(emptyList(), changes)
    }

    private fun deliver(body: String, signature: String?): Pair<HttpStatusCode, List<Change>> {
        val changes = mutableListOf<Change>()
        lateinit var status: HttpStatusCode
        testApplication {
            routing { gitHubWebhook(SECRET) { changes += it } }
            status =
                client
                    .post("/webhooks/github") {
                        signature?.let { header("X-Hub-Signature-256", it) }
                        setBody(body)
                    }
                    .status
        }
        return status to changes
    }
}
