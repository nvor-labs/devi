package org.vorkinn.devi

import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.LinkProperties
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import java.net.InetAddress
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

private const val CONNECT_VPN = "com.tailscale.ipn.CONNECT_VPN"

/** Makes Robolectric's phone one with Tailscale installed, which is off until [connect]. */
class TailscalePhone {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    init {
        val receiver = ComponentName("com.tailscale.ipn", "com.tailscale.ipn.IPNReceiver")
        shadowOf(app.packageManager).run {
            addReceiverIfNotPresent(receiver)
            addIntentFilterForReceiver(receiver, IntentFilter(CONNECT_VPN))
        }
    }

    /** The apps asked to connect, once for each time. */
    fun askedToConnect(): List<String?> =
        shadowOf(app).broadcastIntents.filter { it.action == CONNECT_VPN }.map { it.`package` }

    /** Puts the phone on a network, a VPN or not, where it has [address]. */
    fun connect(vpn: Boolean, address: String) {
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        val transport = if (vpn) NetworkCapabilities.TRANSPORT_VPN else NetworkCapabilities.TRANSPORT_CELLULAR
        val capabilities = ShadowNetworkCapabilities.newInstance().also { shadowOf(it).addTransportType(transport) }
        val properties = LinkProperties().apply { setLinkAddresses(listOf(linkAddress(address))) }
        shadowOf(connectivity).run {
            setNetworkCapabilities(connectivity.activeNetwork, capabilities)
            setLinkProperties(connectivity.activeNetwork, properties)
        }
    }

    /** Its constructor isn't in Android's public API. */
    private fun linkAddress(address: String): LinkAddress =
        ReflectionHelpers.callConstructor(
            LinkAddress::class.java,
            ClassParameter.from(InetAddress::class.java, InetAddress.getByName(address)),
            ClassParameter.from(Int::class.javaPrimitiveType, 32),
        )
}
