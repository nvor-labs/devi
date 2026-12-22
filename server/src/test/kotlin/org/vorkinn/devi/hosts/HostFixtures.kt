package org.vorkinn.devi.hosts

import kotlin.time.Instant

const val TAILNET = "tail1234.ts.net"

/** A device as Tailscale's API describes it, with some of the fields Devi doesn't read. */
fun tailscaleDeviceJson(
    name: String = "nikolai-server",
    os: String = "linux",
    tags: List<String>? = null,
    authorized: Boolean = true,
    isExternal: Boolean = false,
    isEphemeral: Boolean = false,
    lastSeen: String? = null,
) =
    """
    {
      "addresses": ["100.64.0.1"],
      "id": "1",
      "name": "$name.$TAILNET",
      "hostname": "not-unique",
      "os": "$os",
      "authorized": $authorized,
      "isExternal": $isExternal,
      "isEphemeral": $isEphemeral,
      ${tags?.let { all -> """"tags": [${all.joinToString { "\"$it\"" }}],""" }.orEmpty()}
      ${lastSeen?.let { """"lastSeen": "$it",""" }.orEmpty()}
      "connectedToControl": ${lastSeen == null}
    }
    """

fun host(
    name: String = "nikolai-server",
    user: String = "nikolai",
    kind: HostKind = HostKind.SERVER,
    lastSeen: Instant? = null,
) = Host(name, "$name.$TAILNET", user, kind, online = lastSeen == null, lastSeen)
