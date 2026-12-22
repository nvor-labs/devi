package org.vorkinn.devi

import android.annotation.SuppressLint
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// Lint wants onNewToken, which is deprecated: onRegistered replaces it.
@SuppressLint("MissingFirebaseInstanceTokenRefresh")
class DeviMessagingService : FirebaseMessagingService() {

    override fun onRegistered(installationId: String) {
        registered.value = installationId
    }

    override fun onMessageReceived(message: RemoteMessage) = showNotification(this, message.data)

    companion object {
        private val registered = MutableStateFlow<String?>(null)

        /**
         * This app's Firebase installation ID, once Firebase has said what it is. Only kept while the app runs, as it
         * asks again on every launch: telling the server takes the signed-in user's token, which only the UI has.
         */
        val installationId: StateFlow<String?> = registered.asStateFlow()
    }
}
