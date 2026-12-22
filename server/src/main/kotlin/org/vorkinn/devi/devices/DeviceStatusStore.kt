package org.vorkinn.devi.devices

import com.hivemq.client.mqtt.MqttGlobalPublishFilter
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.datatypes.MqttTopic
import com.hivemq.client.mqtt.mqtt5.Mqtt5AsyncClient
import com.hivemq.client.mqtt.mqtt5.Mqtt5Client
import com.hivemq.client.mqtt.mqtt5.message.publish.Mqtt5Publish
import com.hivemq.client.mqtt.mqtt5.message.subscribe.Mqtt5Subscription
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.future.await
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.retainedContainers
import org.vorkinn.devi.notifications.ContainerWatcher

/** The MQTT user countdown-server has for Devi. It may read the tablets and the containers, and not publish at all. */
private const val USER = "devi"

/**
 * Keeps one environment's tablets in [devices], and its host's containers in [containers], as its broker has them, for
 * as long as [run] runs. The other environments' in there are left alone. Without a connection it keeps what it last
 * knew.
 *
 * The broker retains the latest state of each, and sends them all right after the subscription. It drops one whose
 * message has lapsed without telling, so this keeps the time too.
 *
 * @param watcher told of what the broker has of each container, and to start once it has sent what it had before
 * @param settleTime how long after subscribing to wait for those, before dropping what wasn't among them: nothing tells
 *   of a tablet which was removed while there was no connection
 * @param firstRetryDelay how long to wait before connecting again, doubled for each attempt in a row which fails
 */
class DeviceStatusStore(
    private val environment: DeviceEnvironment,
    private val broker: DeviceBroker,
    devices: MutableStateFlow<List<Device>>,
    containers: MutableStateFlow<List<Container>>,
    private val watcher: ContainerWatcher = ContainerWatcher(),
    private val settleTime: Duration = 10.seconds,
    private val firstRetryDelay: Duration = 1.seconds,
    private val maxRetryDelay: Duration = 1.minutes,
) {
    private sealed interface Event {
        /**
         * @param text empty if the topic no longer has one
         * @param lapsesIn how long the broker keeps it
         */
        class Message(val topic: MqttTopic, val text: String, val lapsesIn: Duration) : Event

        /** The time which [timer] kept for the topic's message is up. */
        class Lapsed(val topic: MqttTopic, val timer: Job) : Event

        /** The broker has had the time to send every message it has. */
        data object Settled : Event
    }

    private val kept =
        listOf(retainedDevices(environment, devices), retainedContainers(environment, containers, watcher::seen))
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

    /** Follows the topics over one connection, until it fails. */
    private suspend fun follow(onSubscribed: () -> Unit) {
        val events = Channel<Event>(Channel.UNLIMITED)
        val client = client(events)
        try {
            client.signIn()
            client.subscribeToAll()
            onSubscribed()
            log.info("Following {}'s tablets and containers", environment)
            coroutineScope {
                launch {
                    delay(settleTime)
                    events.send(Event.Settled)
                }
                // A timer for each message the broker has.
                val timers = mutableMapOf<MqttTopic, Job>()
                while (true) {
                    when (val event = events.receive()) {
                        is Event.Message -> {
                            timers.remove(event.topic)?.cancel()
                            if (event.text.isNotEmpty()) timers[event.topic] = launchTimer(event, events)
                            take(event)
                        }
                        // Unless a new message came just as the time was up.
                        is Event.Lapsed ->
                            if (timers[event.topic] === event.timer) {
                                timers -= event.topic
                                itemsOn(event.topic).remove(event.topic)
                            }
                        Event.Settled -> {
                            kept.forEach { it.keepOnly(timers.keys) }
                            watcher.start()
                        }
                    }
                }
            }
        } finally {
            client.disconnect()
        }
    }

    private fun CoroutineScope.launchTimer(message: Event.Message, events: Channel<Event>) = launch {
        delay(message.lapsesIn)
        events.send(Event.Lapsed(message.topic, coroutineContext.job))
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

    private fun Mqtt5Publish.toEvent() =
        Event.Message(
            topic,
            payloadAsBytes.decodeToString(),
            messageExpiryInterval.let { if (it.isPresent) it.asLong.seconds else Duration.INFINITE },
        )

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

    private suspend fun Mqtt5AsyncClient.subscribeToAll() {
        subscribeWith()
            .addSubscriptions(
                kept.map { Mqtt5Subscription.builder().topicFilter(it.topics).qos(MqttQos.AT_LEAST_ONCE).build() }
            )
            .send()
            .orTimeout(broker.timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .await()
    }

    private fun take(message: Event.Message) {
        val items = itemsOn(message.topic)
        if (message.text.isEmpty()) {
            items.remove(message.topic)
            return
        }
        try {
            items.update(message.topic, message.text)
        } catch (e: IllegalArgumentException) {
            log.error("Couldn't read what {}'s broker has on {}", environment, message.topic, e)
        }
    }

    private fun itemsOn(topic: MqttTopic) = kept.first { it.topics.matches(topic) }
}
