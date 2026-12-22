package org.vorkinn.devi

import androidx.compose.runtime.Composable

/** The phone's connection to the tailnet, which is up to the Tailscale app. */
internal fun interface Tailnet {
    /**
     * Nudges the Tailscale app to connect, and waits until it has. Returns at once if there's no need or no such app,
     * and gives up after a while, as Tailscale may be signed out.
     */
    suspend fun connect()
}

@Composable internal expect fun rememberTailnet(): Tailnet
