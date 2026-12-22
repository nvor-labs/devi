package org.vorkinn.devi.hosts

import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What countdown-server has the Pis join the tailnet with. */
private const val PI_TAG = "tag:kiosk"

/** What GitHub Actions' runners join with, for as long as a deploy takes. */
private const val CI_TAG = "tag:ci"

/** The only account the Pis let in. */
private const val PI_USER = "admin"

private const val SERVER_USER = "nikolai"

/** The servers with another account than [SERVER_USER], by name. */
private val OTHER_SERVER_USERS = mapOf("countdown-prod" to "ubuntu")

private val devicesJson = Json { ignoreUnknownKeys = true }

/** Tailscale's list of the machines on the tailnet. */
@Serializable private class Devices(val devices: List<Device>)

@Serializable
private class Device(
    /** The full name, whose first part is unique on the tailnet. `hostname`, the machine's own, may not be. */
    val name: String,
    val os: String,
    val tags: List<String> = emptyList(),
    /** Whether it has been let into the tailnet. */
    val authorized: Boolean,
    /** Whether it's on someone else's tailnet and shared into this one. */
    val isExternal: Boolean = false,
    val isEphemeral: Boolean = false,
    val connectedToControl: Boolean = false,
    /** Left out while it's connected, or if it never has been. */
    val lastSeen: Instant? = null,
)

/**
 * The Pis and servers among the devices which Tailscale lists in [json].
 *
 * @throws IllegalArgumentException if [json] isn't such a list
 */
fun parseHosts(json: String): List<Host> =
    devicesJson.decodeFromString<Devices>(json).devices.mapNotNull { it.toHost() }

private fun Device.toHost(): Host? {
    val kind = kind() ?: return null
    val machine = name.substringBefore('.')
    return Host(
        name = machine,
        address = name,
        user = if (kind == HostKind.PI) PI_USER else OTHER_SERVER_USERS[machine] ?: SERVER_USER,
        kind = kind,
        online = connectedToControl,
        lastSeen = lastSeen,
    )
}

/** Null for what isn't a Pi or a server of the tailnet's own, such as a phone or a CI runner. */
private fun Device.kind(): HostKind? =
    when {
        !authorized || isExternal || isEphemeral || CI_TAG in tags -> null
        PI_TAG in tags -> HostKind.PI
        os == "linux" -> HostKind.SERVER
        else -> null
    }
