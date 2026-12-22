package org.vorkinn.devi.hosts

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** A machine on the tailnet which takes SSH. */
@Serializable
data class Host(
    /** Unique on the tailnet. */
    val name: String,
    /** Its full name on the tailnet, which resolves on any device that's on it. */
    val address: String,
    /** The account to sign in to over SSH. */
    val user: String,
    val kind: HostKind,
    /** Whether it's connected to Tailscale. */
    val online: Boolean,
    /** When it was last connected to Tailscale. Null while it's online, or if it never has been. */
    val lastSeen: Instant?,
)
