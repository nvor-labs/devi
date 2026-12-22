package org.vorkinn.devi.notifications

import kotlinx.rpc.annotations.Rpc

@Rpc
interface NotificationService {
    /** Sends notifications to the app with this Firebase installation ID from now on. */
    suspend fun register(installationId: String)
}
