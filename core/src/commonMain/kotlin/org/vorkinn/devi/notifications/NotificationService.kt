package org.vorkinn.devi.notifications

import kotlinx.coroutines.flow.Flow
import kotlinx.rpc.annotations.Rpc

@Rpc
interface NotificationService {
    /** Sends notifications to the app with this Firebase installation ID from now on. */
    suspend fun register(installationId: String)

    /** The latest notifications, newest first, and again whenever there is another. */
    fun notifications(): Flow<List<SentNotification>>

    /**
     * Answers the notification with this [SentNotification.id] with one of its choices, which is told to whoever sent
     * it. The first answer stands.
     */
    suspend fun answer(id: String, choice: String): AnswerResult
}
