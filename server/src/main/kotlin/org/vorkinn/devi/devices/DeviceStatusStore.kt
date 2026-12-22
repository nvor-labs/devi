package org.vorkinn.devi.devices

import com.hivemq.client.mqtt.MqttGlobalPublishFilter
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt5.Mqtt5AsyncClient
import com.hivemq.client.mqtt.mqtt5.Mqtt5Client
import com.hivemq.client.mqtt.mqtt5.message.publish.Mqtt5Publish
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory

/** The MQTT user countdown-server has for Devi. It may read [TOPICS] and nothing else, and not publish at all. */
private const val USER = "devi"
private const val TOPICS = "v1/devices/+/status"
private const val ID_LEVEL = 2

/**
 * Keeps one environment's tablets in [devices] as its broker has them, for as long as [run] runs. The other
 * environments' tablets in there are left alone. Without a connection it keeps what it last knew.
 *
 * The broker retains each tablet's latest state, and sends them all right after the subscription.
 *
 * @param settleTime how long after subscribing to wait for those, before dropping the tablets which weren't among them:
 *   nothing tells of a tablet which was removed while there was no connection
 * @param firstRetryDelay how long to wait before connecting again, doubled for each attempt in a row which fails
 */
class DeviceStatusStore(
    private val environment: DeviceEnvironment,
    private val broker: DeviceBroker,
    private val devices: MutableStateFlow<List<Device>>,
    private val settleTime: Duration = 10.seconds,
    private val firstRetryDelay: Duration = 1.seconds,
    private val maxRetryDelay: Duration = 1.minutes,
) {
    private sealed interface Event {
        /** @param json empty if the tablet has been removed */
        class Message(val id: String, val json: String) : Event

        /** The broker has had the time to send every tablet it has. */
        data object Settled : Event
    }

    private val log = LoggerFactory.getLogger(DeviceStatusStore::class.java)

    @Suppress("TooGenericExceptionCaught") // Whatever fails, it has to be tried again.
    suspend fun run() {
        var retryDelay = firstRetryDelay
        while (true) {
            try {
                follow(onSubscribed = { retryDelay = firstRetryDelay })
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                // The client may only say that it couldn't connect, and have why further in.
                val cause = generateSequence<Throwable>(e) { it.cause }.last()
                log.warn("No connection to {}'s broker, trying again in {}: {}", environment, retryDelay, "$cause")
            }
            delay(retryDelay)
            retryDelay = minOf(retryDelay * 2, maxRetryDelay)
        }
    }

    /** Follows the tablets over one connection, until it fails. */
    private suspend fun follow(onSubscribed: () -> Unit) {
        val events = Channel<Event>(Channel.UNLIMITED)
        val client = client(events)
        try {
            client.signIn()
            client.subscribeToTablets()
            onSubscribed()
            log.info("Following {}'s tablets", environment)
            coroutineScope {
                launch {
                    delay(settleTime)
                    events.send(Event.Settled)
                }
                val sent = mutableSetOf<String>()
                for (event in events) {
                    when (event) {
                        is Event.Message -> {
                            sent += event.id
                            update(event.id, event.json)
                        }
                        Event.Settled -> keepOnly(sent)
                    }
                }
            }
        } finally {
            client.disconnect()
        }
    }

    /**
     * A client for one connection, which doesn't connect again by itself. [events] fails once the connection is lost.
     */
    private fun client(events: Channel<Event>): Mqtt5AsyncClient {
        val client =
            Mqtt5Client.builder()
                .serverHost(broker.host)
                .serverPort(broker.port)
                .transportConfig()
                .socketConnectTimeout(broker.timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                .mqttConnectTimeout(broker.timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                .applyTransportConfig()
                .addDisconnectedListener { events.close(it.cause) }
                .buildAsync()
        // Before subscribing, so that no message comes too early.
        client.publishes(MqttGlobalPublishFilter.ALL) { events.trySend(it.toEvent()) }
        return client
    }

    private fun Mqtt5Publish.toEvent() = Event.Message(topic.levels[ID_LEVEL], payloadAsBytes.decodeToString())

    private suspend fun Mqtt5AsyncClient.signIn() {
        connectWith()
            .keepAlive(broker.keepAlive.inWholeSeconds.toInt())
            .simpleAuth()
            .username(USER)
            .password(broker.password.toByteArray())
            .applySimpleAuth()
            .send()
            .await()
    }

    private suspend fun Mqtt5AsyncClient.subscribeToTablets() {
        subscribeWith()
            .topicFilter(TOPICS)
            .qos(MqttQos.AT_LEAST_ONCE)
            .send()
            .orTimeout(broker.timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .await()
    }

    private fun update(id: String, json: String) {
        val device = if (json.isEmpty()) null else parse(id, json) ?: return
        devices.update { all ->
            val known = all.find { it.isOwn && it.id == id }
            when {
                device == null -> all - setOfNotNull(known)
                known == null -> all + device
                device.receivedAt < known.receivedAt -> all
                else -> all.map { if (it === known) device else it }
            }
        }
    }

    private fun keepOnly(ids: Set<String>) = devices.update { all -> all.filter { !it.isOwn || it.id in ids } }

    private val Device.isOwn
        get() = environment == this@DeviceStatusStore.environment

    /** Null if [json] can't be read, in which case whatever is known of the tablet stays. */
    private fun parse(id: String, json: String): Device? =
        try {
            parseDevice(id, environment, json)
        } catch (e: IllegalArgumentException) {
            log.error("Couldn't read what {} says of the tablet {}", environment, id, e)
            null
        }
}
