package org.vorkinn.devi.devices

import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt5.Mqtt5BlockingClient
import com.hivemq.client.mqtt.mqtt5.Mqtt5Client
import kotlin.time.Duration.Companion.days
import org.testcontainers.containers.GenericContainer

private const val PORT = 1883
private const val PASSWORD = "test-password"

/** What countdown-server lets Devi do on its broker, and nothing else. `server` stands in for countdown-server. */
private val START =
    """
    cd /mosquitto/config
    mosquitto_passwd -b -c passwords devi $PASSWORD
    mosquitto_passwd -b passwords server $PASSWORD
    printf 'user devi\ntopic read v1/devices/+/status\n\nuser server\ntopic readwrite #\n' > acl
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

    private val written = mutableSetOf<String>()

    val port: Int
        get() = container.firstMappedPort

    /** As `devi` signs in, on [port] if there is something between it and the broker. */
    fun broker(port: Int = this.port, password: String = PASSWORD) = DeviceBroker(container.host, port, password)

    /** Leaves no tablets on the broker. */
    fun reset() {
        written.toList().forEach { remove(it) }
    }

    /** Publishes a tablet's state as countdown-server does. */
    fun write(id: String, json: String) {
        publish(id, json)
        written += id
    }

    fun remove(id: String) {
        publish(id, "")
        written -= id
    }

    private fun publish(id: String, payload: String) {
        server
            .publishWith()
            .topic("v1/devices/$id/status")
            .payload(payload.toByteArray())
            .qos(MqttQos.AT_LEAST_ONCE)
            .retain(true)
            .messageExpiryInterval(30.days.inWholeSeconds)
            .send()
    }
}
