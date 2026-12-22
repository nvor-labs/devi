package org.vorkinn.devi.devices

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc

@Rpc
interface DeviceService {
    /** The tablets of every environment the server follows, as they are now and then on each change. */
    fun devices(): Flow<List<Device>>
}
