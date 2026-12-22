package org.vorkinn.devi.devices

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class DeviceReportTest {

    private fun parse(json: String) = parseDevice(KITCHEN, DeviceEnvironment.DEV, json)

    @Test fun `reads every field and vital`() = assertEquals(device(), parse(deviceJson()))

    @Test
    fun `reads a tablet on an older version`() {
        val old = Device(KITCHEN, DeviceEnvironment.DEV, null, "1.3.0", device().receivedAt, null, null)

        assertEquals(old, parse(OLD_DEVICE_JSON))
    }

    @Test
    fun `reads a tablet which reports no vital it was asked for`() {
        val json =
            """
            {
              "received_at": "2026-01-02T03:04:05Z", "name": "Kitchen", "version": "1.42.0", "status": null,
              "vitals": {
                "cpu_temp_c": null, "throttled": null, "under_voltage": null, "uptime_s": null, "disk_free_mb": null,
                "memory_available_mb": null, "wifi_rssi_dbm": null
              }
            }
            """

        assertEquals(DeviceVitals(null, null, null, null, null, null, null), parse(json).vitals)
    }

    @Test
    fun `reads a time with an offset and microseconds, as Python writes it`() =
        assertEquals(
            Instant.parse("2026-01-02T03:04:05.123456Z"),
            parse(deviceJson(receivedAt = "2026-01-02T03:04:05.123456+00:00")).receivedAt,
        )

    @Test
    fun `ignores keys it doesn't know`() = assertEquals(device(), parse(deviceJson(extra = """, "colour": "blue"""")))

    @Test
    fun `knows every screen state, and has one for the rest`() {
        val states = listOf("awake", "dimmed", "asleep", "cinema")

        assertEquals(
            listOf(DeviceScreen.AWAKE, DeviceScreen.DIMMED, DeviceScreen.ASLEEP, DeviceScreen.UNKNOWN),
            states.map { parse(deviceJson(screen = it)).status?.screen },
        )
    }

    @Test
    fun `knows every Tailscale state, and has one for the rest`() {
        val states = listOf("off", "not-joined", "waiting", "joined", "unknown", "expired")

        assertEquals(
            listOf(
                DeviceTailscale.OFF,
                DeviceTailscale.NOT_JOINED,
                DeviceTailscale.WAITING,
                DeviceTailscale.JOINED,
                DeviceTailscale.UNKNOWN,
                DeviceTailscale.UNKNOWN,
            ),
            states.map { parse(deviceJson(tailscale = it)).status?.tailscale },
        )
    }

    @Test
    fun `refuses what isn't a tablet's state`() {
        assertFailsWith<IllegalArgumentException> { parse("not JSON") }
        assertFailsWith<IllegalArgumentException> { parse("{}") }
        assertFailsWith<IllegalArgumentException> { parse(deviceJson(receivedAt = "yesterday")) }
    }
}
