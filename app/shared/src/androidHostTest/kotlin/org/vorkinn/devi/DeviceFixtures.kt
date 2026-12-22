package org.vorkinn.devi

import androidx.compose.ui.test.MainTestClock
import java.util.Locale
import java.util.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import org.junit.rules.ExternalResource
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.DeviceScreen
import org.vorkinn.devi.devices.DeviceStatus
import org.vorkinn.devi.devices.DeviceTailscale
import org.vorkinn.devi.devices.DeviceVitals

/** When the tests start, by [testClock]. */
val START = Instant.parse("2026-01-02T15:04:00Z")

/** Moves on with the time Compose's tests run in, which only passes when they advance it. */
fun MainTestClock.testClock(): Clock {
    val started = currentTime
    return object : Clock {
        override fun now() = START + (currentTime - started).milliseconds
    }
}

val STATUS =
    DeviceStatus(
        spotifySignedIn = true,
        playerReady = true,
        playerActive = true,
        playing = true,
        activeDevice = "Kitchen tablet",
        sonosGroup = "Kitchen + Hall",
        problem = null,
        screen = DeviceScreen.AWAKE,
        tailscale = DeviceTailscale.JOINED,
    )

val VITALS =
    DeviceVitals(
        cpuTempC = 54.3,
        throttled = false,
        underVoltage = false,
        uptimeS = 93_784,
        diskFreeMb = 12_345,
        memoryAvailableMb = 678,
        wifiRssiDbm = -61,
    )

/** A tablet which reported [age] before [START]. */
fun tablet(
    name: String? = "Kitchen",
    id: String = "a1b2c3d4e5f6",
    environment: DeviceEnvironment = DeviceEnvironment.PRODUCTION,
    age: Duration = 3.minutes,
    status: DeviceStatus? = STATUS,
    vitals: DeviceVitals? = VITALS,
) = Device(id, environment, name, "1.42.0", START - age, status, vitals)

/** Shows times as they are in Britain in winter, wherever the tests run. */
class BritishTime : ExternalResource() {
    private val locale = Locale.getDefault()
    private val timeZone = TimeZone.getDefault()

    override fun before() {
        Locale.setDefault(Locale.UK)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    override fun after() {
        Locale.setDefault(locale)
        TimeZone.setDefault(timeZone)
    }
}
