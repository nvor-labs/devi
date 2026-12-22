package org.vorkinn.devi.devices

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest

class DeviceServiceImplTest {

    private val devices = MutableStateFlow(listOf(device(KITCHEN)))

    @Test
    fun `takes a screenshot of a tablet which is listed`() = runTest {
        val service = DeviceServiceImpl(devices, takeScreenshot = { ScreenshotResult.Refused("asked for $it") })

        assertEquals(ScreenshotResult.Refused("asked for $KITCHEN"), service.screenshot(KITCHEN))
    }

    @Test
    fun `has a tablet which is listed check for an update`() = runTest {
        val service = DeviceServiceImpl(devices, checkForUpdate = { UpdateResult.Refused("asked $it") })

        assertEquals(UpdateResult.Refused("asked $KITCHEN"), service.checkForUpdate(KITCHEN))
    }

    @Test
    fun `asks nothing of a tablet which isn't listed`() = runTest {
        val service = DeviceServiceImpl(devices, { error("$it was asked") }, { error("$it was asked") })

        assertEquals(ScreenshotResult.Refused("This tablet is no longer listed"), service.screenshot(HALL))
        assertEquals(UpdateResult.Refused("This tablet is no longer listed"), service.checkForUpdate(HALL))
    }

    @Test
    fun `says so when it can't find tablets`() = runTest {
        assertEquals(
            ScreenshotResult.Refused("Devi isn't set up to take screenshots"),
            DeviceServiceImpl(devices).screenshot(KITCHEN),
        )
        assertEquals(
            UpdateResult.Refused("Devi isn't set up to update tablets"),
            DeviceServiceImpl(devices).checkForUpdate(KITCHEN),
        )
    }
}
