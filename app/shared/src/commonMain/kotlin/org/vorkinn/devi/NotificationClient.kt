package org.vorkinn.devi

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeout
import kotlinx.rpc.withService
import org.vorkinn.devi.notifications.AnswerResult
import org.vorkinn.devi.notifications.NotificationService
import org.vorkinn.devi.notifications.SentNotification

private val REGISTER_TIMEOUT = 30.seconds
private val ANSWER_TIMEOUT = 30.seconds

/** The part of [DeviClient] which is about notifications. */
class NotificationClient internal constructor(private val server: ServerConnections) {

    /** The latest ones, newest first, for as long as this is collected. */
    fun latest(): Flow<List<SentNotification>> = server.following {
        withService<NotificationService>().notifications()
    }

    /**
     * Answers a notification, as [NotificationService.answer] describes. Null if the server didn't answer, which is
     * safe to try again, as the first answer stands.
     */
    suspend fun answer(id: String, choice: String): AnswerResult? =
        server.askedOnce(ANSWER_TIMEOUT) { withService<NotificationService>().answer(id, choice) }

    /**
     * Has the server send this installation's notifications. Returns once it has taken the ID, trying again until it
     * does, with the same delays as [latest].
     */
    @Suppress("TooGenericExceptionCaught") // Whatever fails, it has to be tried again.
    suspend fun register(installationId: String) {
        var retryDelay = server.firstRetryDelay
        while (true) {
            try {
                withTimeout(REGISTER_TIMEOUT) {
                    server.connected { withService<NotificationService>().register(installationId) }
                }
                return
            } catch (e: Exception) {
                // A lost connection arrives as a CancellationException, so only stop if the caller has cancelled.
                currentCoroutineContext().ensureActive()
                println("Couldn't register for notifications: $e")
            }
            delay(retryDelay)
            retryDelay = minOf(retryDelay * 2, MAX_RETRY_DELAY)
        }
    }
}
