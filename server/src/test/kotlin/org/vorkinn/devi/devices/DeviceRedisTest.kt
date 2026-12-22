package org.vorkinn.devi.devices

import io.lettuce.core.RedisURI
import kotlin.test.Test
import kotlin.test.assertEquals

class DeviceRedisTest {

    @Test
    fun `an environment without an address is off`() {
        assertEquals(emptyMap(), deviceRedis(emptyMap()))
        assertEquals(
            setOf(DeviceEnvironment.DEV),
            deviceRedis(
                    mapOf(
                        "COUNTDOWN_DEV_REDIS_URL" to "redis://dev.example.com:6379",
                        "COUNTDOWN_PROD_REDIS_URL" to "",
                        "COUNTDOWN_PROD_REDIS_PASSWORD" to "",
                    )
                )
                .keys,
        )
    }

    @Test
    fun `each environment has its own address and password`() {
        val redis =
            deviceRedis(
                mapOf(
                    "COUNTDOWN_DEV_REDIS_URL" to "redis://dev.example.com:6379",
                    "COUNTDOWN_DEV_REDIS_PASSWORD" to "dev-password",
                    "COUNTDOWN_PROD_REDIS_URL" to "rediss://prod.example.com:6380",
                    "COUNTDOWN_PROD_REDIS_PASSWORD" to "prod-password",
                )
            )

        val dev = redis.getValue(DeviceEnvironment.DEV)
        val production = redis.getValue(DeviceEnvironment.PRODUCTION)
        assertEquals(listOf("dev.example.com", 6379, false), listOf(dev.host, dev.port, dev.isSsl))
        assertEquals(listOf("prod.example.com", 6380, true), listOf(production.host, production.port, production.isSsl))
        assertEquals("devi" to "dev-password", dev.signIn())
        assertEquals("devi" to "prod-password", production.signIn())
    }

    private fun RedisURI.signIn() =
        credentialsProviderAsync.resolveCredentialsAsync().toCompletableFuture().get().let {
            it.username to it.password.concatToString()
        }
}
