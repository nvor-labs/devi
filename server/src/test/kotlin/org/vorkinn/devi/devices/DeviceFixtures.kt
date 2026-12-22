package org.vorkinn.devi.devices

import kotlin.time.Instant

const val KITCHEN = "a1b2c3d4e5f6"
const val HALL = "0f1e2d3c4b5a"

/** What a tablet on the current version has countdown-server store. */
fun deviceJson(
    name: String = "Kitchen",
    receivedAt: String = "2026-01-02T03:04:05Z",
    screen: String = "awake",
    tailscale: String = "joined",
    extra: String = "",
) =
    """
    {
      "received_at": "$receivedAt",
      "name": "$name",
      "version": "1.42.0",
      "status": {
        "spotify_signed_in": true,
        "player_ready": true,
        "player_active": true,
        "playing": false,
        "active_device": "Kitchen tablet",
        "sonos_group": "Kitchen + Hall",
        "problem": "No connection to Sonos",
        "screen": "$screen",
        "tailscale": "$tailscale"
      },
      "vitals": {
        "cpu_temp_c": 54.3,
        "throttled": false,
        "under_voltage": true,
        "uptime_s": 93784,
        "disk_free_mb": 12345,
        "memory_available_mb": 678,
        "wifi_rssi_dbm": -61
      }
      $extra
    }
    """

/** What a tablet on an older version has countdown-server store. */
const val OLD_DEVICE_JSON =
    """{"received_at": "2026-01-02T03:04:05Z", "name": null, "version": "1.3.0", "status": null, "vitals": null}"""

/** The tablet [deviceJson] describes. */
fun device(id: String = KITCHEN, environment: DeviceEnvironment = DeviceEnvironment.DEV) =
    Device(
        id = id,
        environment = environment,
        name = "Kitchen",
        version = "1.42.0",
        receivedAt = Instant.parse("2026-01-02T03:04:05Z"),
        status =
            DeviceStatus(
                spotifySignedIn = true,
                playerReady = true,
                playerActive = true,
                playing = false,
                activeDevice = "Kitchen tablet",
                sonosGroup = "Kitchen + Hall",
                problem = "No connection to Sonos",
                screen = DeviceScreen.AWAKE,
                tailscale = DeviceTailscale.JOINED,
            ),
        vitals =
            DeviceVitals(
                cpuTempC = 54.3,
                throttled = false,
                underVoltage = true,
                uptimeS = 93784,
                diskFreeMb = 12345,
                memoryAvailableMb = 678,
                wifiRssiDbm = -61,
            ),
    )
