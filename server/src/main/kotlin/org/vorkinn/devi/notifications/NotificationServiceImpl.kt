package org.vorkinn.devi.notifications

class NotificationServiceImpl(private val installations: Installations) : NotificationService {
    override suspend fun register(installationId: String) = installations.register(installationId)
}
