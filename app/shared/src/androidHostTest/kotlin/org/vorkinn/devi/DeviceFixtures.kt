package org.vorkinn.devi

import androidx.compose.ui.test.MainTestClock
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import org.junit.rules.ExternalResource
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerHealth
import org.vorkinn.devi.containers.ContainerStatus
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.DeviceScreen
import org.vorkinn.devi.devices.DeviceStatus
import org.vorkinn.devi.devices.DeviceTailscale
import org.vorkinn.devi.devices.DeviceVitals
import org.vorkinn.devi.devices.ScreenshotResult
import org.vorkinn.devi.devices.UpdateResult
import org.vorkinn.devi.hosts.Host
import org.vorkinn.devi.hosts.HostKind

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

/** A healthy container which started two hours before [START], and was reported [age] before it. */
fun container(
    name: String = "caddy",
    host: String = "countdown-prod",
    environment: DeviceEnvironment = DeviceEnvironment.PRODUCTION,
    project: String? = "home-stack",
    status: ContainerStatus = ContainerStatus.RUNNING,
    exitCode: Int = 0,
    health: ContainerHealth? = ContainerHealth.HEALTHY,
    finishedAt: Instant? = null,
    age: Duration = 1.minutes,
) = Container(host, name, environment, project, status, exitCode, health, START - 2.hours, finishedAt, START - age)

/** For a list in which nothing is restarted. */
val NO_RESTARTS = Restarts(CoroutineScope(EmptyCoroutineContext)) { error("${it.name} was restarted") }

/** For a page on which no screenshot is taken. */
val NO_SCREENSHOT: suspend (id: String) -> ScreenshotResult = { error("A screenshot of $it was taken") }

val NO_UPDATE: suspend (id: String) -> UpdateResult = { error("$it was to check for an update") }

/** A server on the tailnet, which is online unless it has a [lastSeen]. */
fun host(
    name: String = "nikolai-server",
    user: String = "nikolai",
    kind: HostKind = HostKind.SERVER,
    online: Boolean = true,
    lastSeen: Instant? = null,
) = Host(name, "$name.tail1234.ts.net", user, kind, online, lastSeen)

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
