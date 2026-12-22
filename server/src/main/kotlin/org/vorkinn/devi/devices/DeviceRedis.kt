package org.vorkinn.devi.devices

import io.lettuce.core.RedisURI
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration

/** The Redis user countdown-server has for Devi. */
private const val USER = "devi"
private val TIMEOUT = 10.seconds

/** How to reach each environment's Redis. One without an address, as when running locally, is off and left out. */
fun deviceRedis(env: Map<String, String>): Map<DeviceEnvironment, RedisURI> =
    mapOf(DeviceEnvironment.PRODUCTION to "COUNTDOWN_PROD_REDIS", DeviceEnvironment.DEV to "COUNTDOWN_DEV_REDIS")
        .mapNotNull { (environment, prefix) ->
            env["${prefix}_URL"]
                ?.takeIf { it.isNotBlank() }
                ?.let { url -> environment to redisUri(url, env["${prefix}_PASSWORD"].orEmpty()) }
        }
        .toMap()

fun redisUri(url: String, password: String): RedisURI =
    RedisURI.builder(RedisURI.create(url))
        .withAuthentication(USER, password)
        .withTimeout(TIMEOUT.toJavaDuration())
        .build()
        .apply {
            // Otherwise Lettuce introduces itself with CLIENT SETINFO, which the user isn't allowed to run.
            libraryName = ""
            libraryVersion = ""
        }
