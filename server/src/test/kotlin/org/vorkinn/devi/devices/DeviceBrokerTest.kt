package org.vorkinn.devi.devices

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DeviceBrokerTest {

    private fun brokers(vararg env: Pair<String, String>) =
        deviceBrokers(mapOf(*env)).mapValues { (_, broker) -> Triple(broker.host, broker.port, broker.password) }

    @Test
    fun `an environment without an address is off`() {
        assertEquals(emptyMap(), brokers())
        assertEquals(
            mapOf(DeviceEnvironment.DEV to Triple("dev.example.com", 1883, "")),
            brokers(
                "COUNTDOWN_DEV_MQTT_HOST" to "dev.example.com",
                "COUNTDOWN_PROD_MQTT_HOST" to "",
                "COUNTDOWN_PROD_MQTT_PORT" to "1883",
                "COUNTDOWN_PROD_MQTT_PASSWORD" to "",
            ),
        )
    }

    @Test
    fun `each environment has its own address, port and password`() =
        assertEquals(
            mapOf(
                DeviceEnvironment.PRODUCTION to Triple("prod.example.com", 1884, "prod-password"),
                DeviceEnvironment.DEV to Triple("dev.example.com", 1883, "dev-password"),
            ),
            brokers(
                "COUNTDOWN_DEV_MQTT_HOST" to "dev.example.com",
                "COUNTDOWN_DEV_MQTT_PASSWORD" to "dev-password",
                "COUNTDOWN_PROD_MQTT_HOST" to "prod.example.com",
                "COUNTDOWN_PROD_MQTT_PORT" to "1884",
                "COUNTDOWN_PROD_MQTT_PASSWORD" to "prod-password",
            ),
        )

    @Test
    fun `says which port makes no sense`() {
        val failure =
            assertFailsWith<IllegalArgumentException> {
                brokers("COUNTDOWN_DEV_MQTT_HOST" to "dev.example.com", "COUNTDOWN_DEV_MQTT_PORT" to "mqtt")
            }

        assertEquals("COUNTDOWN_DEV_MQTT_PORT isn't a port: mqtt", failure.message)
    }
}
