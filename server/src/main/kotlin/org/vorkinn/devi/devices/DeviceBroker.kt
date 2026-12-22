package org.vorkinn.devi.devices

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_PORT = 1883

/**
 * How to reach the MQTT broker an environment's countdown-server publishes to.
 *
 * @param keepAlive how long the connection may be silent before checking that the broker still answers
 * @param timeout how long the broker may take to let Devi in
 */
class DeviceBroker(
    val host: String,
    val port: Int,
    val password: String,
    val keepAlive: Duration = 30.seconds,
    val timeout: Duration = 10.seconds,
)

/** Each environment's broker. One without an address, as when running locally, is off and left out. */
fun deviceBrokers(env: Map<String, String>): Map<DeviceEnvironment, DeviceBroker> =
    mapOf(DeviceEnvironment.PRODUCTION to "COUNTDOWN_PROD_MQTT", DeviceEnvironment.DEV to "COUNTDOWN_DEV_MQTT")
        .mapNotNull { (environment, prefix) ->
            env["${prefix}_HOST"]
                ?.takeIf { it.isNotBlank() }
                ?.let { host ->
                    environment to DeviceBroker(host, port(env, "${prefix}_PORT"), env["${prefix}_PASSWORD"].orEmpty())
                }
        }
        .toMap()

private fun port(env: Map<String, String>, name: String): Int {
    val value = env[name]?.takeIf { it.isNotBlank() } ?: return DEFAULT_PORT
    return requireNotNull(value.toIntOrNull()) { "$name isn't a port: $value" }
}
