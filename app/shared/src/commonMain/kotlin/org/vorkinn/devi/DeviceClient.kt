package org.vorkinn.devi

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.withService
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceService
import org.vorkinn.devi.devices.ScreenshotResult
import org.vorkinn.devi.devices.UpdateResult

/** Longer than the server waits for the tablet, for the picture to come over too. */
private val SCREENSHOT_TIMEOUT = 30.seconds

/** Longer than the server waits for the tablet, which has more to tell than that there was no answer. */
private val UPDATE_TIMEOUT = 90.seconds

/** The part of [DeviClient] which is about tablets. */
class DeviceClient internal constructor(private val server: ServerConnections) {

    /** The tablets of every environment, for as long as this is collected. */
    fun all(): Flow<List<Device>> = server.following { withService<DeviceService>().devices() }

    /** Has the server take a picture of a tablet's screen, as [DeviceService.screenshot] describes. */
    suspend fun screenshot(id: String): ScreenshotResult =
        server.askedOnce(SCREENSHOT_TIMEOUT) { withService<DeviceService>().screenshot(id) }
            ?: ScreenshotResult.Refused("No answer from the server")

    /** Has the server tell a tablet to check for an update, as [DeviceService.checkForUpdate] describes. */
    suspend fun checkForUpdate(id: String): UpdateResult =
        server.askedOnce(UPDATE_TIMEOUT) { withService<DeviceService>().checkForUpdate(id) }
            ?: UpdateResult.Refused("No answer from the server. The tablet may be checking all the same")
}
