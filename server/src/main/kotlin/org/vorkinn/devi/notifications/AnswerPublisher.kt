package org.vorkinn.devi.notifications

import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt5.Mqtt5AsyncClient
import com.hivemq.client.mqtt.mqtt5.Mqtt5Client
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.future.await
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory

private const val DEFAULT_PORT = 1883

/** The only user the broker has, and the only one who may publish. Senders read without signing in. */
private const val USER = "devi"

/** How long the broker keeps an answer for a sender which subscribes late. */
private val KEPT = 7.days

/**
 * How to reach the MQTT broker of Devi's own, which the answers to notifications are published on.
 *
 * @param timeout how long the broker may take to let Devi in
 */
class AnswerBroker(val host: String, val port: Int, val password: String, val timeout: Duration = 10.seconds)

/** Null without a host, as when running locally: then no answer is published. */
fun answerBroker(env: Map<String, String>): AnswerBroker? {
    val host = env["NOTIFY_MQTT_HOST"]?.takeIf { it.isNotBlank() } ?: return null
    val port = env["NOTIFY_MQTT_PORT"]?.takeIf { it.isNotBlank() }
    return AnswerBroker(
        host,
        if (port == null) DEFAULT_PORT
        else requireNotNull(port.toIntOrNull()) { "NOTIFY_MQTT_PORT isn't a port: $port" },
        env["NOTIFY_MQTT_PASSWORD"].orEmpty(),
    )
}

/**
 * Publishes each answer for whoever sent the notification, at `devi/notifications/<id>/response`, for as long as [run]
 * runs. The broker keeps it for a week, for a sender which subscribes late.
 *
 * While the broker can't be reached the answers wait here, in memory, so a restart then loses them. The app's list has
 * them all the same.
 *
 * @param firstRetryDelay how long to wait before connecting again, doubled for each attempt in a row which fails
 */
class AnswerPublisher(
    private val broker: AnswerBroker,
    private val firstRetryDelay: Duration = 1.seconds,
    private val maxRetryDelay: Duration = 1.minutes,
) {
    private val log = LoggerFactory.getLogger(AnswerPublisher::class.java)
    private val queue = Channel<SentNotification>(Channel.UNLIMITED)

    /** Has [run] publish the answer [answered] has. One without an answer is left out. */
    fun publish(answered: SentNotification) {
        if (answered.answer != null) queue.trySend(answered)
    }

    @Suppress("TooGenericExceptionCaught") // Whatever fails, it has to be tried again.
    suspend fun run() {
        // The one which a lost connection kept from being published.
        var waiting: SentNotification? = null
        var retryDelay = firstRetryDelay
        while (true) {
            val client = client()
            try {
                client.signIn()
                retryDelay = firstRetryDelay
                while (true) {
                    val next = waiting ?: queue.receive()
                    waiting = next
                    client.publish(next)
                    waiting = null
                }
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                // The client may only say that it couldn't connect, and have why further in.
                val cause = generateSequence<Throwable>(e) { it.cause }.last()
                log.warn("No connection to the answers' broker, trying again in {}: {}", retryDelay, "$cause")
            } finally {
                client.disconnect()
            }
            delay(retryDelay)
            retryDelay = minOf(retryDelay * 2, maxRetryDelay)
        }
    }

    /** A client for one connection, which doesn't connect again by itself. */
    private fun client(): Mqtt5AsyncClient =
        Mqtt5Client.builder()
            .serverHost(broker.host)
            .serverPort(broker.port)
            .transportConfig()
            .socketConnectTimeout(broker.timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .mqttConnectTimeout(broker.timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .applyTransportConfig()
            .buildAsync()

    private suspend fun Mqtt5AsyncClient.signIn() {
        connectWith()
            .simpleAuth()
            .username(USER)
            .password(broker.password.toByteArray())
            .applySimpleAuth()
            .send()
            .await()
    }

    /** Returns once the broker has it. */
    private suspend fun Mqtt5AsyncClient.publish(answered: SentNotification) {
        val answer = checkNotNull(answered.answer)
        val payload = buildJsonObject {
            put("id", answered.id)
            put("choice", answer.choice)
            put("answeredAt", "${answer.answeredAt}")
        }
        publishWith()
            .topic("devi/notifications/${answered.id}/response")
            .payload("$payload".toByteArray())
            .qos(MqttQos.AT_LEAST_ONCE)
            .retain(true)
            .messageExpiryInterval(KEPT.inWholeSeconds)
            .send()
            .await()
    }
}
