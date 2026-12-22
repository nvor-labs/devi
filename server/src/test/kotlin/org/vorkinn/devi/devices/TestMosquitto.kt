package org.vorkinn.devi.devices

import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt5.Mqtt5BlockingClient
import com.hivemq.client.mqtt.mqtt5.Mqtt5Client
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import org.testcontainers.containers.GenericContainer
import org.vorkinn.devi.containers.HOST

private const val PORT = 1883
private const val PASSWORD = "test-password"

/**
 * What countdown-server lets Devi do on its broker, and nothing else. `server` stands in for countdown-server and
 * Telegraf.
 */
private val START =
    """
    cd /mosquitto/config
    mosquitto_passwd -b -c passwords devi $PASSWORD
    mosquitto_passwd -b passwords server $PASSWORD
    printf 'user devi\ntopic read v1/devices/+/status\ntopic read v1/hosts/+/containers/+\n\n' > acl
    printf 'user server\ntopic readwrite #\n' >> acl
    printf 'listener $PORT\npassword_file /mosquitto/config/passwords\nacl_file /mosquitto/config/acl\n' > test.conf
    chown mosquitto passwords acl
    chmod 600 passwords acl
    exec mosquitto -c test.conf
    """
        .trimIndent()

/**
 * A broker like countdown-server's, in a container which every test shares. Testcontainers removes it once the tests
 * are done.
 */
object TestMosquitto {
    private val container =
        GenericContainer("eclipse-mosquitto:2.1.4-alpine").withExposedPorts(PORT).withCommand("sh", "-c", START).also {
            it.start()
        }

    private val server: Mqtt5BlockingClient =
        Mqtt5Client.builder().serverHost(container.host).serverPort(container.firstMappedPort).buildBlocking().also {
            it.connectWith().simpleAuth().username("server").password(PASSWORD.toByteArray()).applySimpleAuth().send()
        }

    /** The topics which have a message. */
    private val written = mutableSetOf<String>()

    val port: Int
        get() = container.firstMappedPort

    /** As `devi` signs in, on [port] if there is something between it and the broker. */
    fun broker(port: Int = this.port, password: String = PASSWORD) = DeviceBroker(container.host, port, password)

    /** Leaves no tablets or containers on the broker. */
    fun reset() {
        written.toList().forEach { publish(it, "") }
    }

    /** Publishes a tablet's state as countdown-server does. */
    fun write(id: String, json: String, expiry: Duration = 30.days) = publish(deviceTopic(id), json, expiry)

    fun remove(id: String) = publish(deviceTopic(id), "")

    /** Publishes a container's state as Telegraf does. */
    fun writeContainer(name: String, json: String, expiry: Duration = 5.minutes) =
        publish("v1/hosts/$HOST/containers/$name", json, expiry)

    private fun deviceTopic(id: String) = "v1/devices/$id/status"

    private fun publish(topic: String, payload: String, expiry: Duration = 30.days) {
        server
            .publishWith()
            .topic(topic)
            .payload(payload.toByteArray())
            .qos(MqttQos.AT_LEAST_ONCE)
            .retain(true)
            .messageExpiryInterval(expiry.inWholeSeconds)
            .send()
        if (payload.isEmpty()) written -= topic else written += topic
    }
}
