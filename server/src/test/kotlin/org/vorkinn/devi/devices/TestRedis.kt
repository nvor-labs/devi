package org.vorkinn.devi.devices

import io.lettuce.core.RedisClient
import io.lettuce.core.RedisURI
import io.lettuce.core.api.sync.RedisCommands
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import org.testcontainers.containers.GenericContainer

private const val PASSWORD = "test-password"

/** What countdown-server lets Devi do in its Redis, and nothing else. */
private const val DEVI_RULES =
    "on >$PASSWORD ~v1:device-status &v1:device-status:changed -@all +hgetall +hget +subscribe +unsubscribe +ping"

/**
 * A Redis like countdown-server's, in a container which every test shares. Testcontainers removes it once the tests are
 * done.
 */
object TestRedis {
    private val container = GenericContainer("redis:8.12-alpine").withExposedPorts(6379).also { it.start() }

    private val client = RedisClient.create("redis://${container.host}:${container.firstMappedPort}")

    /** Signed in as the default user, which may do anything. */
    val admin: RedisCommands<String, String> = client.connect().sync()

    /** Empties Redis, and makes a new `devi` user. */
    fun reset() {
        admin.flushall()
        admin.aclDeluser("devi")
        acl("SETUSER", "devi", *DEVI_RULES.split(" ").toTypedArray())
        admin.aclLogReset()
    }

    /** Runs an ACL command as redis-cli would, as Lettuce has no way to give its rules as text. */
    fun acl(vararg args: String) {
        val result = container.execInContainer("redis-cli", "ACL", *args)
        check(result.stdout.trim() == "OK") { "ACL ${args.first()} said: ${result.stdout}${result.stderr}" }
    }

    /** As `devi` signs in, on [port] if there is something between it and Redis. */
    fun uri(port: Int = container.firstMappedPort): RedisURI =
        redisUri("redis://${container.host}:$port", PASSWORD).apply { timeout = 2.seconds.toJavaDuration() }

    val port: Int
        get() = container.firstMappedPort

    /** Writes a tablet's state as countdown-server does, and tells of it unless [publish] is false. */
    fun write(id: String, json: String, publish: Boolean = true) {
        admin.hset("v1:device-status", id, json)
        if (publish) admin.publish("v1:device-status:changed", id)
    }

    fun remove(id: String) {
        admin.hdel("v1:device-status", id)
        admin.publish("v1:device-status:changed", id)
    }
}
