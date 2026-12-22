package org.vorkinn.devi.containers

import java.util.Base64
import org.vorkinn.devi.devices.DeviceEnvironment

internal const val SSH_PORT = 22

/**
 * How to reach a Docker host over SSH, as a user whose key can restart its containers and nothing else.
 *
 * @param hostKey the host's public key as in a known_hosts file, without the name: its type and then its base64
 * @param privateKey the user's private key, as ssh-keygen writes it
 */
class RestartHost(val address: String, val hostKey: String, val privateKey: ByteArray, val port: Int = SSH_PORT)

/**
 * Each environment's host. One without an address, as when running locally, is left out, and nothing on it can be
 * restarted.
 */
fun restartHosts(env: Map<String, String>): Map<DeviceEnvironment, RestartHost> =
    mapOf(DeviceEnvironment.PRODUCTION to "COUNTDOWN_PROD_SSH", DeviceEnvironment.DEV to "COUNTDOWN_DEV_SSH")
        .mapNotNull { (environment, prefix) ->
            env["${prefix}_HOST"]
                ?.takeIf { it.isNotBlank() }
                ?.let { address ->
                    val hostKey = required(env, "${prefix}_HOST_KEY")
                    val privateKey = Base64.getDecoder().decode(required(env, "RESTART_SSH_PRIVATE_KEY_BASE64"))
                    environment to RestartHost(address, hostKey, privateKey)
                }
        }
        .toMap()

private fun required(env: Map<String, String>, name: String): String =
    requireNotNull(env[name]?.takeIf { it.isNotBlank() }) { "$name isn't set" }
