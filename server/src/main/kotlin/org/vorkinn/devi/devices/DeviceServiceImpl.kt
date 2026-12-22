package org.vorkinn.devi.devices

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** @param takeScreenshot of the tablet with an ID, or null if Devi can't, as when running locally */
class DeviceServiceImpl(
    private val devices: StateFlow<List<Device>>,
    private val takeScreenshot: (suspend (id: String) -> ScreenshotResult)? = null,
) : DeviceService {
    override fun devices(): Flow<List<Device>> = devices

    override suspend fun screenshot(id: String): ScreenshotResult =
        when {
            devices.value.none { it.id == id } -> ScreenshotResult.Refused("This tablet is no longer listed")
            takeScreenshot == null -> ScreenshotResult.Refused("Devi isn't set up to take screenshots")
            else -> takeScreenshot(id)
        }
}
