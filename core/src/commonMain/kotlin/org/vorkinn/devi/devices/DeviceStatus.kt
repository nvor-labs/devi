package org.vorkinn.devi.devices

import kotlinx.serialization.Serializable

/** What a tablet is doing. */
@Serializable
data class DeviceStatus(
    val spotifySignedIn: Boolean,
    val playerReady: Boolean,
    val playerActive: Boolean,
    val playing: Boolean,
    /** The device Spotify plays on. */
    val activeDevice: String?,
    val sonosGroup: String?,
    /** What is wrong with the tablet right now, in words. */
    val problem: String?,
    val screen: DeviceScreen,
    val tailscale: DeviceTailscale,
)
