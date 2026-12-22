package org.vorkinn.devi.devices

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class DeviceServiceImpl(private val devices: StateFlow<List<Device>>) : DeviceService {
    override fun devices(): Flow<List<Device>> = devices
}
