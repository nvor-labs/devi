package org.vorkinn.devi.notifications

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.rsaKeyPair

class FcmSenderTest {

    private class Received(val authorization: String?, val body: String)

    private val received = LinkedBlockingQueue<Received>()

    /** What FCM answers for each installation: 200 unless listed here. */
    private val answers = mutableMapOf<String, Pair<Int, String>>()

    private val hangUps = mutableSetOf<String>()

    private fun installation(request: String) =
        Json.parseToJsonElement(request).jsonObject.getValue("message").jsonObject.getValue("fid").jsonPrimitive.content

    /** Stands in for both Google's token endpoint and FCM. */
    private val google =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/token") { exchange ->
                val body = """{"access_token":"google-token","expires_in":3600,"token_type":"Bearer"}""".toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            createContext("/v1/projects/test-project/messages:send") { exchange ->
                val request = exchange.requestBody.readBytes().decodeToString()
                received.add(Received(exchange.requestHeaders.getFirst("Authorization"), request))
                // Hangs up without an answer, once.
                if (hangUps.remove(installation(request))) return@createContext exchange.close()
                val (status, body) = answers.entries.firstOrNull { "\"${it.key}\"" in request }?.value ?: (200 to "{}")
                val bytes = body.toByteArray()
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }

    private val url = "http://127.0.0.1:${google.address.port}"

    private val serviceAccount = run {
        val key = Base64.getMimeEncoder().encodeToString(rsaKeyPair().private.encoded).replace("\r\n", "\\n")
        val json =
            """{"type":"service_account","project_id":"test-project","private_key_id":"1",""" +
                """"private_key":"-----BEGIN PRIVATE KEY-----\n$key\n-----END PRIVATE KEY-----\n",""" +
                """"client_email":"devi@test-project.iam.gserviceaccount.com","client_id":"1",""" +
                """"token_uri":"$url/token"}"""
        Base64.getEncoder().encodeToString(json.toByteArray())
    }

    private val installations = Installations(null)

    private val notification =
        Notification("Checks failed", "devi#1: Add webhooks", Subject.PullRequest("https://example.com/1"))

    @AfterTest fun tearDown() = google.stop(0)

    private fun next() = checkNotNull(received.poll(10, TimeUnit.SECONDS)) { "Nothing was sent" }

    private fun sending(block: suspend (FcmSender) -> Unit) = runBlocking {
        val sender = FcmSender(serviceAccount, installations, url)
        val job = launch(kotlinx.coroutines.Dispatchers.Default) { sender.run() }
        block(sender)
        job.cancelAndJoin()
    }

    @Test
    fun `each installation gets a high priority data message`() = sending { sender ->
        installations.register("phone")

        sender.send(notification)

        val request = next()
        assertEquals("Bearer google-token", request.authorization)
        assertEquals(
            Json.parseToJsonElement(
                """{"message":{"fid":"phone","android":{"priority":"HIGH"},"data":{"title":"Checks failed",""" +
                    """"body":"devi#1: Add webhooks","url":"https://example.com/1"}}}"""
            ),
            Json.parseToJsonElement(request.body),
        )
    }

    @Test
    fun `a container's message says which it is, and has no link`() = sending { sender ->
        installations.register("phone")

        sender.send(
            Notification(
                "Container unhealthy",
                "caddy on nikolai-server",
                Subject.Container(DeviceEnvironment.DEV, "nikolai-server", "caddy"),
            )
        )

        assertEquals(
            Json.parseToJsonElement(
                """{"title":"Container unhealthy","body":"caddy on nikolai-server","environment":"DEV",""" +
                    """"host":"nikolai-server","container":"caddy"}"""
            ),
            Json.parseToJsonElement(next().body).jsonObject.getValue("message").jsonObject.getValue("data"),
        )
    }

    @Test
    fun `an unregistered installation is forgotten, and no other failure is`() = sending { sender ->
        answers["gone"] =
            404 to """{"error":{"code":404,"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}"""
        answers["wrong-project"] = 404 to """{"error":{"code":404,"status":"NOT_FOUND"}}"""
        answers["broken"] = 500 to "not json"
        listOf("gone", "wrong-project", "broken", "phone").forEach { installations.register(it) }

        sender.send(notification)
        sender.send(notification)

        // Four sends for the first, and three for the second, which leaves out the one that has gone.
        repeat(7) { next() }
        assertEquals(setOf("wrong-project", "broken", "phone"), installations.all())
    }

    @Test
    fun `a dropped connection doesn't stop the sending`() = sending { sender ->
        hangUps += "phone"
        installations.register("phone")

        sender.send(notification)
        next()
        sender.send(notification.copy(title = "Merge conflict"))

        assertTrue("Merge conflict" in next().body)
    }
}
