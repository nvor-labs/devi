package org.vorkinn.devi.notifications

import com.hivemq.client.mqtt.MqttGlobalPublishFilter
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt5.Mqtt5BlockingClient
import com.hivemq.client.mqtt.mqtt5.Mqtt5Client
import com.hivemq.client.mqtt.mqtt5.message.publish.Mqtt5Publish
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import org.testcontainers.containers.GenericContainer

private const val PORT = 1883
private const val PASSWORD = "test: pass'word"

/**
 * The broker for the answers, in a container which every test shares, started with [START] as docker-compose.yml starts
 * the real one. Testcontainers removes it once the tests are done.
 */
object TestAnswerBroker {
    /** What docker-compose.yml has the broker run, which a test holds it to. */
    val START =
        """
        set -e
        cd /mosquitto/config
        printf '%s\n%s\n' "${'$'}DEVI_PASSWORD" "${'$'}DEVI_PASSWORD" | mosquitto_passwd -c passwords devi
        printf 'topic read devi/notifications/+/response\n\nuser devi\ntopic write devi/notifications/+/response\n' > acl
        printf 'listener 1883\nallow_anonymous true\npassword_file /mosquitto/config/passwords\n' > devi.conf
        printf 'acl_file /mosquitto/config/acl\npersistence true\npersistence_location /mosquitto/data/\n' >> devi.conf
        chown mosquitto passwords acl
        chmod 600 passwords acl
        exec mosquitto -c devi.conf
        """
            .trimIndent()

    private val container =
        GenericContainer("eclipse-mosquitto:2.1.4-alpine")
            .withExposedPorts(PORT)
            .withEnv("DEVI_PASSWORD", PASSWORD)
            .withCommand("sh", "-c", START)
            .also { it.start() }

    /** As Devi's server signs in. */
    fun broker(password: String = PASSWORD, timeout: Duration = 10.seconds) =
        AnswerBroker(container.host, container.firstMappedPort, password, timeout)

    /** Stops answering, without closing its port, until [resume]. */
    fun pause() {
        container.dockerClient.pauseContainerCmd(container.containerId).exec()
    }

    fun resume() {
        container.dockerClient.unpauseContainerCmd(container.containerId).exec()
    }

    /** A sender, which has no password. */
    fun sender(): Mqtt5BlockingClient =
        Mqtt5Client.builder().serverHost(container.host).serverPort(container.firstMappedPort).buildBlocking().also {
            it.connect()
        }

    /**
     * The first message which [wanted] that a sender gets which subscribes to [topic] now, or null if none comes in
     * [wait].
     */
    fun retained(
        topic: String,
        wait: Duration = 10.seconds,
        wanted: (Mqtt5Publish) -> Boolean = { true },
    ): Mqtt5Publish? {
        val sender = sender()
        try {
            return sender.publishes(MqttGlobalPublishFilter.ALL).use { publishes ->
                sender.subscribeWith().topicFilter(topic).qos(MqttQos.AT_LEAST_ONCE).send()
                val until = System.nanoTime() + wait.inWholeNanoseconds
                generateSequence {
                        publishes.receive(maxOf(until - System.nanoTime(), 0), TimeUnit.NANOSECONDS).orElse(null)
                    }
                    .firstOrNull(wanted)
            }
        } finally {
            sender.disconnect()
        }
    }
}
