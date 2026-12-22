package org.vorkinn.devi.devices

import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy

private const val ID_LEVEL = 2

@OptIn(ExperimentalSerializationApi::class)
private val reportJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    namingStrategy = JsonNamingStrategy.SnakeCase
}

/** What countdown-server publishes of a tablet. These names are its keys in snake case, so don't rename them. */
@Serializable
private class Report(
    val receivedAt: Instant,
    val name: String?,
    val version: String,
    val status: Status?,
    val vitals: Vitals?,
)

@Serializable
private class Status(
    val spotifySignedIn: Boolean,
    val playerReady: Boolean,
    val playerActive: Boolean,
    val playing: Boolean,
    val activeDevice: String?,
    val sonosGroup: String?,
    val problem: String?,
    val screen: String,
    val tailscale: String,
)

@Serializable
private class Vitals(
    val cpuTempC: Double?,
    val throttled: Boolean?,
    val underVoltage: Boolean?,
    val uptimeS: Long?,
    val diskFreeMb: Long?,
    val memoryAvailableMb: Long?,
    val wifiRssiDbm: Int?,
)

/** The [environment]'s part of [devices], which its countdown-server publishes to its broker. */
fun retainedDevices(environment: DeviceEnvironment, devices: MutableStateFlow<List<Device>>) =
    RetainedItems(
        topics = "v1/devices/+/status",
        items = devices,
        topicOf = { if (it.environment == environment) "v1/devices/${it.id}/status" else null },
        reportedAt = { it.receivedAt },
        parse = { levels, json -> parseDevice(levels[ID_LEVEL], environment, json) },
    )

/**
 * The tablet [id], from what countdown-server publishes of it.
 *
 * @throws IllegalArgumentException if [json] isn't that
 */
fun parseDevice(id: String, environment: DeviceEnvironment, json: String): Device {
    val report = reportJson.decodeFromString<Report>(json)
    return Device(
        id = id,
        environment = environment,
        name = report.name,
        version = report.version,
        receivedAt = report.receivedAt,
        status = report.status?.toDeviceStatus(),
        vitals = report.vitals?.toDeviceVitals(),
    )
}

private fun Status.toDeviceStatus() =
    DeviceStatus(
        spotifySignedIn = spotifySignedIn,
        playerReady = playerReady,
        playerActive = playerActive,
        playing = playing,
        activeDevice = activeDevice,
        sonosGroup = sonosGroup,
        problem = problem,
        screen =
            when (screen) {
                "awake" -> DeviceScreen.AWAKE
                "dimmed" -> DeviceScreen.DIMMED
                "asleep" -> DeviceScreen.ASLEEP
                else -> DeviceScreen.UNKNOWN
            },
        tailscale =
            when (tailscale) {
                "off" -> DeviceTailscale.OFF
                "not-joined" -> DeviceTailscale.NOT_JOINED
                "waiting" -> DeviceTailscale.WAITING
                "joined" -> DeviceTailscale.JOINED
                else -> DeviceTailscale.UNKNOWN
            },
    )

private fun Vitals.toDeviceVitals() =
    DeviceVitals(
        cpuTempC = cpuTempC,
        throttled = throttled,
        underVoltage = underVoltage,
        uptimeS = uptimeS,
        diskFreeMb = diskFreeMb,
        memoryAvailableMb = memoryAvailableMb,
        wifiRssiDbm = wifiRssiDbm,
    )
