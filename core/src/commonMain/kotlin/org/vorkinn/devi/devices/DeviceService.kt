package org.vorkinn.devi.devices

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc

@Rpc
interface DeviceService {
    /** The tablets of every environment the server follows, as they are now and then on each change. */
    fun devices(): Flow<List<Device>>

    /**
     * Takes a picture of what one of the [devices] shows, and returns it, or why there is none. It takes 20 seconds at
     * most. Neither the tablet nor the server keeps the picture.
     *
     * @param id the [Device.id]
     */
    suspend fun screenshot(id: String): ScreenshotResult
}
