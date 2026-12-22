package org.vorkinn.devi.notifications

import kotlinx.coroutines.flow.Flow

class NotificationServiceImpl(private val installations: Installations, private val centre: NotificationCentre) :
    NotificationService {
    override suspend fun register(installationId: String) = installations.register(installationId)

    override fun notifications(): Flow<List<SentNotification>> = centre.notifications

    override suspend fun answer(id: String, choice: String): AnswerResult = centre.answer(id, choice)
}
