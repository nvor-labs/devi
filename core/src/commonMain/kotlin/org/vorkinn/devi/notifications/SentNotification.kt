package org.vorkinn.devi.notifications

import kotlin.time.Instant
import kotlinx.serialization.Serializable

/**
 * A [notification] as the server keeps it.
 *
 * @param answer which of its choices the user picked, or null until then
 */
@Serializable
data class SentNotification(
    val id: String,
    val sentAt: Instant,
    val notification: Notification,
    val answer: Answer? = null,
)

/** @param choice one of the notification's choices */
@Serializable data class Answer(val choice: String, val answeredAt: Instant)

/** What came of answering a notification. */
@Serializable
enum class AnswerResult {
    TAKEN,
    /** Someone answered it first, and that stands. */
    ANSWERED_BEFORE,
    /** It's no longer kept, or doesn't have that choice. */
    GONE,
}
