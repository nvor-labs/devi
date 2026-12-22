package org.vorkinn.devi.notifications

import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt5.exceptions.Mqtt5PubAckException
import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

class AnswerPublisherTest {

    /** A new one for each test, as the broker keeps the answers. */
    private val id = UUID.randomUUID().toString()
    private val topic = "devi/notifications/$id/response"

    private fun answered(id: String = this.id, choice: String = "Approve") =
        SentNotification(
            id,
            Instant.parse("2026-12-22T12:00:00Z"),
            Notification("Deploy?", "", Subject.Sender("ci", null), listOf("Approve", "Deny")),
            Answer(choice, Instant.parse("2026-12-22T12:00:05Z")),
        )

    private fun publishing(broker: AnswerBroker = TestAnswerBroker.broker(), block: suspend (AnswerPublisher) -> Unit) =
        runBlocking {
            val publisher = AnswerPublisher(broker, firstRetryDelay = 100.milliseconds)
            val job = launch(Dispatchers.Default) { publisher.run() }
            try {
                block(publisher)
            } finally {
                job.cancelAndJoin()
            }
        }

    @Test
    fun `an answer waits under the notification's ID for a sender which subscribes later, for a week`() = publishing {
        it.publish(answered())
        // Once it's there, what a sender gets which subscribes after that.
        assertNotNull(TestAnswerBroker.retained(topic))

        val message = assertNotNull(TestAnswerBroker.retained(topic))
        assertEquals(
            Json.parseToJsonElement("""{"id":"$id","choice":"Approve","answeredAt":"2026-12-22T12:00:05Z"}"""),
            Json.parseToJsonElement(message.payloadAsBytes.decodeToString()),
        )
        assertTrue(message.isRetain, "Not retained")
        val lapsesIn = message.messageExpiryInterval.asLong
        assertTrue(lapsesIn in 7.days.inWholeSeconds - 60..7.days.inWholeSeconds, "Lapses in $lapsesIn seconds")
    }

    @Test
    fun `a sender which listens to every answer gets it as it's given`() = publishing { publisher ->
        coroutineScope {
            launch(Dispatchers.Default) {
                delay(1.seconds)
                publisher.publish(answered())
            }

            // Past what it kept from other tests.
            val message = TestAnswerBroker.retained("devi/notifications/+/response") { "${it.topic}" == topic }

            assertNotNull(message)
        }
    }

    @Test
    fun `only Devi can publish an answer, and a sender can read nothing else`() = publishing { publisher ->
        val sender = TestAnswerBroker.sender()
        assertFailsWith<Mqtt5PubAckException> {
            sender.publishWith().topic(topic).payload("{}".toByteArray()).qos(MqttQos.AT_LEAST_ONCE).retain(true).send()
        }
        sender.disconnect()
        assertNull(TestAnswerBroker.retained(topic, wait = 1.seconds))

        // Devi itself can't publish anywhere else either, which shows as nothing there for anyone to read.
        publisher.publish(answered())
        assertNotNull(TestAnswerBroker.retained(topic))
        assertNull(
            TestAnswerBroker.retained("#", wait = 1.seconds)?.takeUnless {
                "${it.topic}".startsWith("devi/notifications/")
            }
        )
    }

    @Test
    fun `with the wrong password nothing is published`() =
        publishing(TestAnswerBroker.broker(password = "wrong")) {
            it.publish(answered())

            assertNull(TestAnswerBroker.retained(topic, wait = 2.seconds))
        }

    @Test
    fun `answers given while the broker doesn't answer are published once it does, in order`() =
        publishing(TestAnswerBroker.broker(timeout = 1.seconds)) { publisher ->
            val second = UUID.randomUUID().toString()
            TestAnswerBroker.pause()
            try {
                publisher.publish(answered())
                publisher.publish(answered(second, "Deny"))
                delay(3.seconds)
            } finally {
                TestAnswerBroker.resume()
            }

            assertNotNull(TestAnswerBroker.retained(topic))
            val later = assertNotNull(TestAnswerBroker.retained("devi/notifications/$second/response"))
            assertTrue("\"Deny\"" in later.payloadAsBytes.decodeToString())
        }

    @Test
    fun `after a lost connection the answers are published over a new one, in order`() {
        val broker = TestAnswerBroker.broker()
        CutProxy(broker.host, broker.port).use { proxy ->
            publishing(AnswerBroker("127.0.0.1", proxy.port, broker.password, 2.seconds)) { publisher ->
                val (second, third) = List(2) { UUID.randomUUID().toString() }
                publisher.publish(answered())
                assertNotNull(TestAnswerBroker.retained(topic))

                proxy.cut()
                publisher.publish(answered(second, "Deny"))
                publisher.publish(answered(third))

                assertNotNull(TestAnswerBroker.retained("devi/notifications/$second/response"))
                assertNotNull(TestAnswerBroker.retained("devi/notifications/$third/response"))
                assertTrue(proxy.connections >= 2, "Only ${proxy.connections} connection")
            }
        }
    }

    @Test
    fun `docker-compose starts the real broker as this one is`() {
        // Compose takes a dollar sign for a variable of its own unless there are two.
        val compose = Path.of("../docker-compose.yml").readText().lines().map { it.trim().replace("$$", "$") }

        TestAnswerBroker.START.lines().forEach { line ->
            assertTrue(line in compose, "Not in docker-compose.yml: $line")
        }
    }

    @Test
    fun `without a host there is no broker, and the port is 1883 unless it's set`() {
        assertNull(answerBroker(mapOf("NOTIFY_MQTT_PASSWORD" to "secret")))
        val broker =
            assertNotNull(answerBroker(mapOf("NOTIFY_MQTT_HOST" to "mqtt", "NOTIFY_MQTT_PASSWORD" to "secret")))
        assertEquals(listOf("mqtt", 1883, "secret"), listOf(broker.host, broker.port, broker.password))
        assertEquals(1884, answerBroker(mapOf("NOTIFY_MQTT_HOST" to "mqtt", "NOTIFY_MQTT_PORT" to "1884"))?.port)
    }
}
