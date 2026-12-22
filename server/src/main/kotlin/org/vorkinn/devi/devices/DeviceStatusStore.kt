package org.vorkinn.devi.devices

import io.lettuce.core.ClientOptions
import io.lettuce.core.MaintNotificationsConfig
import io.lettuce.core.RedisChannelHandler
import io.lettuce.core.RedisClient
import io.lettuce.core.RedisConnectionStateListener
import io.lettuce.core.RedisURI
import io.lettuce.core.TimeoutOptions
import io.lettuce.core.codec.StringCodec
import io.lettuce.core.protocol.ProtocolVersion
import io.lettuce.core.pubsub.RedisPubSubAdapter
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection
import java.io.IOException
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

private const val STATUS_KEY = "v1:device-status"
private const val CHANGED_CHANNEL = "v1:device-status:changed"

/**
 * Keeps one environment's tablets in [devices] as its countdown-server has them in Redis, for as long as [run] runs.
 * The other environments' tablets in there are left alone. Without a connection it keeps what it last knew.
 *
 * It only sends the commands countdown-server lets the user `devi` run: HGETALL, HGET, SUBSCRIBE and PING.
 *
 * @param pingInterval how often to check that Redis still answers, as a connection can die without a word
 * @param firstRetryDelay how long to wait before connecting again, doubled for each attempt in a row which fails
 */
class DeviceStatusStore(
    private val environment: DeviceEnvironment,
    private val redis: RedisURI,
    private val devices: MutableStateFlow<List<Device>>,
    private val pingInterval: Duration = 30.seconds,
    private val firstRetryDelay: Duration = 1.seconds,
    private val maxRetryDelay: Duration = 1.minutes,
) {
    private val log = LoggerFactory.getLogger(DeviceStatusStore::class.java)

    @Suppress("TooGenericExceptionCaught") // Whatever fails, it has to be tried again.
    suspend fun run() {
        val client = RedisClient.create()
        client.options =
            ClientOptions.builder()
                // It would subscribe again but not read again what changed in between, so run does it all.
                .autoReconnect(false)
                // Takes other commands on the connection that is subscribed, which RESP2 doesn't.
                .protocolVersion(ProtocolVersion.RESP3)
                .timeoutOptions(TimeoutOptions.enabled())
                // Asked for with CLIENT, which the user isn't allowed to run.
                .maintNotificationsConfig(MaintNotificationsConfig.disabled())
                .build()
        try {
            var retryDelay = firstRetryDelay
            while (true) {
                try {
                    follow(client, onRead = { retryDelay = firstRetryDelay })
                } catch (e: Exception) {
                    // A closed connection can cancel a command, so only stop if the store has been.
                    currentCoroutineContext().ensureActive()
                    // Lettuce says only that it couldn't connect, and has why, such as a wrong password, further in.
                    val cause = generateSequence<Throwable>(e) { it.cause }.last()
                    log.warn("No connection to {}'s Redis, trying again in {}: {}", environment, retryDelay, "$cause")
                }
                delay(retryDelay)
                retryDelay = minOf(retryDelay * 2, maxRetryDelay)
            }
        } finally {
            client.shutdownAsync()
        }
    }

    /** Follows the tablets over one connection, until it fails. */
    private suspend fun follow(client: RedisClient, onRead: () -> Unit) {
        val connection = client.connectPubSubAsync(StringCodec.UTF8, redis).await()
        try {
            val changes = changes(connection)
            val commands = connection.async()
            // Before reading, so that a change made meanwhile isn't missed.
            commands.subscribe(CHANGED_CHANNEL).await()
            replaceAll(commands.hgetall(STATUS_KEY).await())
            onRead()
            log.info("Following {}'s tablets", environment)
            coroutineScope {
                launch {
                    while (true) {
                        delay(pingInterval)
                        commands.ping().await()
                    }
                }
                for (id in changes) replace(id, commands.hget(STATUS_KEY, id).await())
            }
        } finally {
            connection.closeAsync()
        }
    }

    /** The IDs of the tablets [connection] says have changed. Fails once the connection is lost. */
    private fun changes(connection: StatefulRedisPubSubConnection<String, String>): Channel<String> {
        val changes = Channel<String>(Channel.UNLIMITED)
        connection.addListener(
            object : RedisPubSubAdapter<String, String>() {
                override fun message(channel: String, message: String) {
                    changes.trySend(message)
                }
            }
        )
        connection.addListener(
            object : RedisConnectionStateListener {
                override fun onRedisDisconnected(connection: RedisChannelHandler<*, *>) {
                    changes.close(IOException("The connection was lost"))
                }
            }
        )
        return changes
    }

    private fun replaceAll(entries: Map<String, String>) = devices.update { all ->
        val (own, others) = all.partition { it.environment == environment }
        others + entries.mapNotNull { (id, json) -> parse(id, json) ?: own.find { it.id == id } }
    }

    /** @param json null if the tablet has been removed */
    private fun replace(id: String, json: String?) {
        val device = json?.let { parse(id, it) ?: return }
        devices.update { all ->
            all.filterNot { it.environment == environment && it.id == id } + listOfNotNull(device)
        }
    }

    /** Null if [json] can't be read, in which case whatever is known of the tablet stays. */
    private fun parse(id: String, json: String): Device? =
        try {
            parseDevice(id, environment, json)
        } catch (e: IllegalArgumentException) {
            log.error("Couldn't read what {} has of the tablet {}", environment, id, e)
            null
        }
}
