package org.vorkinn.devi.hosts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class TailscaleHostsTest {

    private fun hosts(vararg devices: String) = parseHosts("""{ "devices": [${devices.joinToString()}] }""")

    @Test
    fun `a machine tagged as a kiosk is a Pi, signed in to as admin`() {
        assertEquals(
            listOf(host("the-max-mix-2", user = "admin", kind = HostKind.PI)),
            hosts(tailscaleDeviceJson("the-max-mix-2", tags = listOf("tag:kiosk"))),
        )
    }

    @Test
    fun `any other Linux machine is a server, signed in to as nikolai`() {
        assertEquals(
            listOf(host("nikolai-server"), host("new-server")),
            hosts(tailscaleDeviceJson("nikolai-server"), tailscaleDeviceJson("new-server", tags = listOf("tag:web"))),
        )
    }

    @Test
    fun `production is signed in to as ubuntu`() {
        assertEquals(listOf(host("countdown-prod", user = "ubuntu")), hosts(tailscaleDeviceJson("countdown-prod")))
    }

    @Test
    fun `leaves out what isn't a Pi or a server of the tailnet's own`() {
        val others =
            arrayOf(
                tailscaleDeviceJson("phone", os = "android"),
                tailscaleDeviceJson("laptop", os = "macOS"),
                tailscaleDeviceJson("runner", tags = listOf("tag:ci")),
                tailscaleDeviceJson("short-lived", isEphemeral = true),
                tailscaleDeviceJson("shared-in", isExternal = true),
                tailscaleDeviceJson("awaiting-approval", tags = listOf("tag:kiosk"), authorized = false),
            )

        assertEquals(emptyList(), hosts(*others))
    }

    @Test
    fun `says when a machine which isn't connected was last seen`() {
        assertEquals(
            listOf(host("nikolai-server", lastSeen = Instant.parse("2026-01-02T03:04:05Z"))),
            hosts(tailscaleDeviceJson("nikolai-server", lastSeen = "2026-01-02T03:04:05Z")),
        )
    }
}
