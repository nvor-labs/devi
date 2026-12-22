package org.vorkinn.devi.containers

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.vorkinn.devi.devices.DeviceEnvironment

private val PRIVATE_KEY =
    "RESTART_SSH_PRIVATE_KEY_BASE64" to Base64.getEncoder().encodeToString("the key\n".toByteArray())

class RestartHostTest {

    private fun hosts(vararg env: Pair<String, String>) =
        restartHosts(mapOf(*env)).mapValues { (_, it) ->
            listOf(it.address, it.port, it.hostKey, it.privateKey.decodeToString())
        }

    @Test
    fun `an environment without an address is left out`() {
        assertEquals(emptyMap(), hosts())
        assertEquals(
            mapOf(DeviceEnvironment.DEV to listOf("dev.example.com", 22, "ssh-ed25519 AAAAdev", "the key\n")),
            hosts(
                "COUNTDOWN_DEV_SSH_HOST" to "dev.example.com",
                "COUNTDOWN_DEV_SSH_HOST_KEY" to "ssh-ed25519 AAAAdev",
                "COUNTDOWN_PROD_SSH_HOST" to "",
                PRIVATE_KEY,
            ),
        )
    }

    @Test
    fun `each environment has its own address and host key, and they share a private key`() =
        assertEquals(
            mapOf(
                DeviceEnvironment.PRODUCTION to listOf("prod.example.com", 22, "ssh-ed25519 AAAAprod", "the key\n"),
                DeviceEnvironment.DEV to listOf("dev.example.com", 22, "ssh-ed25519 AAAAdev", "the key\n"),
            ),
            hosts(
                "COUNTDOWN_DEV_SSH_HOST" to "dev.example.com",
                "COUNTDOWN_DEV_SSH_HOST_KEY" to "ssh-ed25519 AAAAdev",
                "COUNTDOWN_PROD_SSH_HOST" to "prod.example.com",
                "COUNTDOWN_PROD_SSH_HOST_KEY" to "ssh-ed25519 AAAAprod",
                PRIVATE_KEY,
            ),
        )

    @Test
    fun `says what an address is missing`() {
        val address = "COUNTDOWN_DEV_SSH_HOST" to "dev.example.com"
        val hostKey = "COUNTDOWN_DEV_SSH_HOST_KEY" to "ssh-ed25519 AAAAdev"

        assertEquals(
            listOf("COUNTDOWN_DEV_SSH_HOST_KEY isn't set", "RESTART_SSH_PRIVATE_KEY_BASE64 isn't set"),
            listOf(
                assertFailsWith<IllegalArgumentException> { hosts(address, PRIVATE_KEY) }.message,
                assertFailsWith<IllegalArgumentException> { hosts(address, hostKey) }.message,
            ),
        )
    }
}
