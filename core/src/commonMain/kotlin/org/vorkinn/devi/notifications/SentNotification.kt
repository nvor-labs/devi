package org.vorkinn.devi.notifications

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** A [notification] as the server keeps it. */
@Serializable data class SentNotification(val id: String, val sentAt: Instant, val notification: Notification)
