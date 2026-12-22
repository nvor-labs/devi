package org.vorkinn.devi

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

private const val TAILSCALE = "com.tailscale.ipn"

/** 100.64.0.0/10, which Tailscale gives out addresses from. Mobile networks may too. */
private val TAILSCALE_ADDRESS = Regex("""100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\..*""")

private val TIMEOUT = 10.seconds
private val CHECK_INTERVAL = 100.milliseconds

@Composable
internal actual fun rememberTailnet(): Tailnet {
    val context = LocalContext.current
    return remember(context) { AndroidTailnet(context) }
}

private class AndroidTailnet(private val context: Context) : Tailnet {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    override suspend fun connect() {
        val nudge = Intent("$TAILSCALE.CONNECT_VPN").setPackage(TAILSCALE)
        val installed = context.packageManager.queryBroadcastReceivers(nudge, 0).isNotEmpty()
        if (!installed || isConnected()) return
        context.sendBroadcast(nudge)
        // Tailscale doesn't answer, so look for its VPN instead.
        withTimeoutOrNull(TIMEOUT) { while (!isConnected()) delay(CHECK_INTERVAL) }
    }

    /** Whether the VPN that's on, if any, is Tailscale's. */
    private fun isConnected(): Boolean {
        val network = connectivity.activeNetwork
        val isVpn =
            connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val addresses = connectivity.getLinkProperties(network)?.linkAddresses.orEmpty()
        return isVpn && addresses.any { it.address.hostAddress.orEmpty().matches(TAILSCALE_ADDRESS) }
    }
}
