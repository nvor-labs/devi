package org.vorkinn.devi.devices

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Without [takeScreenshot] and [checkForUpdate], as when running locally, Devi can't do either.
 *
 * @param takeScreenshot of the tablet with an ID
 * @param checkForUpdate has the tablet with an ID do so
 */
class DeviceServiceImpl(
    private val devices: StateFlow<List<Device>>,
    private val takeScreenshot: (suspend (id: String) -> ScreenshotResult)? = null,
    private val checkForUpdate: (suspend (id: String) -> UpdateResult)? = null,
) : DeviceService {
    override fun devices(): Flow<List<Device>> = devices

    override suspend fun screenshot(id: String): ScreenshotResult =
        when {
            !isListed(id) -> ScreenshotResult.Refused(NOT_LISTED)
            takeScreenshot == null -> ScreenshotResult.Refused("Devi isn't set up to take screenshots")
            else -> takeScreenshot(id)
        }

    override suspend fun checkForUpdate(id: String): UpdateResult =
        when {
            !isListed(id) -> UpdateResult.Refused(NOT_LISTED)
            checkForUpdate == null -> UpdateResult.Refused("Devi isn't set up to update tablets")
            else -> checkForUpdate.invoke(id)
        }

    private fun isListed(id: String) = devices.value.any { it.id == id }

    private companion object {
        const val NOT_LISTED = "This tablet is no longer listed"
    }
}
