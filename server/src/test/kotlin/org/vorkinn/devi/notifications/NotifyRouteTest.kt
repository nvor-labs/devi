package org.vorkinn.devi.notifications

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import java.net.Socket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class NotifyRouteTest {

    private val sent = mutableListOf<Notification>()
    private val cancelled = mutableListOf<Pair<String, String>>()

    /** Keeps each under `id-1`, `id-2` and so on. */
    private fun take(notification: Notification): SentNotification {
        sent += notification
        return SentNotification("id-${sent.size}", Instant.parse("2026-12-22T12:00:00Z"), notification)
    }

    /** Only backup's first is there to cancel. */
    private fun cancel(sender: String, id: String): Boolean {
        cancelled += sender to id
        return sender == "backup" && id == "id-1"
    }

    private fun notification(title: String, body: String, link: String? = null, sender: String = "backup") =
        Notification(title, body, Subject.Sender(sender, link))

    private fun post(path: String = "/notify/backup", request: HttpRequestBuilder.() -> Unit) = posting {
        post(path, request).status
    }

    private fun <T> posting(limit: Int = 30, block: suspend Posting.() -> T): T {
        var result: Result<T>? = null
        testApplication {
            routing { notify(RateLimit(limit, 1.minutes), ::take, ::cancel) }
            result = runCatching {
                Posting { path, request -> client.post(path) { request() } }.block()
            }
        }
        return result!!.getOrThrow()
    }

    private fun <T> requesting(limit: Int = 30, block: suspend HttpClient.() -> T): T {
        var result: Result<T>? = null
        testApplication {
            routing { notify(RateLimit(limit, 1.minutes), ::take, ::cancel) }
            result = runCatching { client.block() }
        }
        return result!!.getOrThrow()
    }

    private suspend fun HttpResponse.json() = Json.parseToJsonElement(bodyAsText()).jsonObject

    private fun interface Posting {
        suspend fun post(path: String, request: HttpRequestBuilder.() -> Unit): HttpResponse
    }

    @Test
    fun `the body is the message, and headers have the title and the link`() {
        val status = post {
            header("Title", "Backup failed")
            header("Click", "https://backup.vorkinn.org/runs/1")
            setBody("Disk full")
        }

        assertEquals(HttpStatusCode.OK, status)
        assertEquals(listOf(notification("Backup failed", "Disk full", "https://backup.vorkinn.org/runs/1")), sent)
    }

    @Test
    fun `ntfy's other names for the headers work too`() {
        post {
            header("X-Title", "Backup failed")
            header("X-Click", "https://backup.vorkinn.org")
            setBody("Disk full")
        }
        post {
            header("t", "Backup failed")
            header("m", "Disk full")
        }

        assertEquals(
            listOf(
                notification("Backup failed", "Disk full", "https://backup.vorkinn.org"),
                notification("Backup failed", "Disk full"),
            ),
            sent,
        )
    }

    @Test
    fun `the query can have everything, as Sonarr sends it`() {
        post {
            parameter("title", "Sonarr - Episode Grabbed")
            parameter("message", "Søndag – 1x01")
            parameter("priority", "3")
            parameter("click", "https://sonarr.vorkinn.org")
        }

        assertEquals(
            listOf(notification("Sonarr - Episode Grabbed", "Søndag – 1x01", "https://sonarr.vorkinn.org")),
            sent,
        )
    }

    @Test
    fun `JSON names the sender as its topic, and headers can have the rest, as Beszel sends it`() {
        listOf("/notify", "/notify/").forEach { path ->
            val status = posting {
                post(path) {
                        contentType(ContentType.Application.Json)
                        header("Title", "Server down")
                        setBody("""{ "topic": "beszel", "message": "No answer", "markdown": false }""")
                    }
                    .status
            }
            assertEquals(HttpStatusCode.OK, status, path)
        }

        assertEquals(List(2) { notification("Server down", "No answer", sender = "beszel") }, sent)
    }

    @Test
    fun `JSON can have the title and the link itself`() {
        post("/notify") {
            setBody(
                """{ "topic": "backup", "title": "Backup failed", "message": "Disk full", """ +
                    """"click": "https://backup.vorkinn.org" }"""
            )
        }

        assertEquals(listOf(notification("Backup failed", "Disk full", "https://backup.vorkinn.org")), sent)
    }

    @Test
    fun `without a title, the sender's name is it`() {
        post { setBody("Disk full") }

        assertEquals(listOf(notification("backup", "Disk full")), sent)
    }

    @Test
    fun `a title alone is enough`() {
        post { header("Title", "Backup failed") }

        assertEquals(listOf(notification("Backup failed", "")), sent)
    }

    @Test
    fun `nothing at all is refused`() {
        assertEquals(HttpStatusCode.BadRequest, post { setBody(" \n") })
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `a link which isn't https is dropped, and the message isn't`() {
        val links =
            listOf(
                "http://192.168.1.2:8989",
                "javascript:alert(1)",
                "https://",
                "https://a b",
                "https://a/" + "b".repeat(1000),
            )
        links.forEach { link ->
            post {
                parameter("click", link)
                setBody("Disk full")
            }
        }

        assertEquals(links.map { notification("backup", "Disk full") }, sent)
    }

    @Test
    fun `a sender which can't be a topic is refused`() {
        val statuses =
            listOf("a%20b", "a.b", "%F0%9F%94%B4", "a".repeat(65)).map {
                post("/notify/$it") { setBody("Disk full") }
            } + post("/notify") { setBody("""{ "topic": "a/b", "message": "Disk full" }""") }

        assertEquals(List(5) { HttpStatusCode.BadRequest }, statuses)
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `JSON which isn't an object with a topic is refused`() {
        listOf("not json", "[]", "{}", """{ "topic": 1 }""", """{ "topic": ["backup"] }""").forEach { body ->
            assertEquals(HttpStatusCode.BadRequest, post("/notify") { setBody(body) }, body)
        }
    }

    @Test
    fun `up to four kilobytes are taken, and no more`() {
        assertEquals(HttpStatusCode.OK, post { setBody("ø".repeat(2045)) }) // And "backup", the title.
        assertEquals(HttpStatusCode.PayloadTooLarge, post { setBody("ø".repeat(2046)) })
        assertEquals(HttpStatusCode.PayloadTooLarge, post { setBody("a".repeat(1_000_000)) })
        assertEquals(HttpStatusCode.PayloadTooLarge, post("/notify") { setBody(" ".repeat(1_000_000)) })
        assertEquals(1, sent.size)
    }

    @Test
    fun `too many at once are refused, for that sender only`() {
        val statuses =
            posting(limit = 1) {
                listOf(
                    post("/notify/backup") { setBody("Disk full") }.status,
                    post("/notify/backup") { setBody("Disk full") }.status,
                    post("/notify/beszel") { setBody("Server down") }.status,
                )
            }

        assertEquals(listOf(HttpStatusCode.OK, HttpStatusCode.TooManyRequests, HttpStatusCode.OK), statuses)
    }

    @Test
    fun `the answer is JSON, with an error if there is one`() {
        val (taken, refused) =
            posting {
                listOf("Disk full", "").map { body ->
                    val response = post("/notify/backup") { setBody(body) }
                    assertEquals(ContentType.Application.Json, response.contentType()?.withoutParameters())
                    Json.parseToJsonElement(response.bodyAsText()).jsonObject
                }
            }

        assertEquals("backup", taken.getValue("topic").jsonPrimitive.content)
        assertEquals("400", refused.getValue("http").jsonPrimitive.content)
        assertEquals("No title or message", refused.getValue("error").jsonPrimitive.content)
    }

    @Test
    fun `the answer has the ID which the notification is kept under`() {
        val ids = requesting {
            List(2) { post("/notify/backup") { setBody("Disk full") }.json().getValue("id").jsonPrimitive.content }
        }

        assertEquals(listOf("id-1", "id-2"), ids)
    }

    @Test
    fun `a sender cancels its notification by the ID, as ntfy deletes one`() {
        val (status, answer) =
            requesting {
                val response = delete("/notify/backup/id-1")
                response.status to response.json()
            }

        assertEquals(HttpStatusCode.OK, status)
        assertEquals(
            Json.parseToJsonElement("""{"id":"id-1","event":"message_delete","topic":"backup"}"""),
            answer,
        )
        assertEquals(listOf("backup" to "id-1"), cancelled)
    }

    @Test
    fun `cancelling what isn't there, or under another name, is not found`() {
        val answers = requesting {
            listOf("/notify/backup/id-2", "/notify/sonarr/id-1").map { path ->
                val response = delete(path)
                response.status to response.json().getValue("error").jsonPrimitive.content
            }
        }

        assertEquals(List(2) { HttpStatusCode.NotFound to "No such notification from this sender" }, answers)
    }

    @Test
    fun `cancelling doesn't count as sending`() {
        val statuses =
            requesting(limit = 1) {
                List(3) { delete("/notify/backup/id-1").status } +
                    post("/notify/backup") { setBody("Disk full") }.status
            }

        assertEquals(List(4) { HttpStatusCode.OK }, statuses)
    }

    @Test
    fun `choices come in a header or in JSON`() {
        post {
            header("Choices", "Approve, Deny")
            setBody("Deploy?")
        }
        post {
            header("X-Choices", "Yes")
            setBody("Deploy?")
        }
        post("/notify") {
            setBody("""{"topic":"backup","message":"Deploy?","choices":["Approve","Deny","Later"]}""")
        }

        assertEquals(
            listOf(listOf("Approve", "Deny"), listOf("Yes"), listOf("Approve", "Deny", "Later")),
            sent.map { it.choices },
        )
    }

    @Test
    fun `choices which can't be shown as buttons are refused, and nothing is sent`() {
        val long = "a".repeat(41)
        val statuses =
            listOf("A, B, C, D", "Approve, , Deny", "Approve, Deny, Approve", long).map {
                post {
                    header("Choices", it)
                    setBody("Deploy?")
                }
            } +
                listOf("""["A", 1]""", """"Approve"""", "[]").map {
                    post("/notify") { setBody("""{"topic":"backup","message":"Deploy?","choices":$it}""") }
                }

        assertEquals(List(7) { HttpStatusCode.BadRequest }, statuses)
        assertEquals(emptyList(), sent)
    }

    @Test
    fun `ntfy's own actions are not choices`() {
        post {
            header("Actions", "view, Open portal, https://backup.vorkinn.org")
            setBody("Disk full")
        }

        assertEquals(listOf(emptyList()), sent.map { it.choices })
    }

    /** Over a real connection, as the test client never turns headers into bytes. */
    @Test
    fun `headers can be in UTF-8`() {
        val server =
            embeddedServer(Netty, port = 0, host = "127.0.0.1") {
                    routing { notify(RateLimit(30, 1.minutes), ::take, ::cancel) }
                }
                .start()
        try {
            val port = runBlocking { server.engine.resolvedConnectors().first().port }
            Socket("127.0.0.1", port).use { socket ->
                val request =
                    listOf(
                            "POST /notify/backup HTTP/1.1",
                            "Host: devi",
                            "Title: Sikkerhetskopi på nå 🔴",
                            "Content-Length: 4",
                            "Connection: close",
                            "",
                            "Full",
                        )
                        .joinToString("\r\n")
                socket.getOutputStream().apply { write(request.toByteArray()) }.flush()
                assertTrue(socket.getInputStream().readBytes().decodeToString().startsWith("HTTP/1.1 200"))
            }
        } finally {
            server.stop(0, 0)
        }

        assertEquals(listOf(notification("Sikkerhetskopi på nå 🔴", "Full")), sent)
    }
}
