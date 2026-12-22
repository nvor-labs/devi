package org.vorkinn.devi

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.net.toUri
import com.google.firebase.messaging.FirebaseMessaging
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.suspendCancellableCoroutine
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import org.vorkinn.devi.devices.DeviceEnvironment

private const val ISSUER = "https://id.vorkinn.org"
private const val CLIENT_ID = "e319f492-918e-4955-b597-f61f1eb845a8"

class MainActivity : ComponentActivity() {
    private lateinit var authService: AuthorizationService
    private var authState by mutableStateOf<AuthState?>(null)

    /** The environment whose containers to show, until the UI does. */
    private var containersOf by mutableStateOf<DeviceEnvironment?>(null)

    private val loginLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val response = AuthorizationResponse.fromIntent(result.data!!)
            authService.performTokenRequest(response!!.createTokenExchangeRequest()) { tokens, error ->
                if (tokens != null) {
                    authState = AuthState(response, null).apply { update(tokens, error) }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        authService = AuthorizationService(this)
        // The intent stays the same when Android brings the activity back.
        if (savedInstanceState == null) containersOf = intent.containersOf

        AuthorizationServiceConfiguration.fetchFromIssuer(ISSUER.toUri()) { config, _ ->
            loginLauncher.launch(authService.getAuthorizationRequestIntent(signInRequest(config!!)))
        }
        setContent {
            val state = authState
            if (state == null) {
                Text("Logging in…")
            } else {
                val client = remember(state) { DeviClient({ state.freshAccessToken(authService) }) }
                App(client, containersOf, onContainersShow = { containersOf = null })
                Notifications(client)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.containersOf?.let { containersOf = it }
    }
}

/** Asks to show notifications, and has the server send them here. */
@Composable
private fun Notifications(client: DeviClient) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(client) {
        // Answers through DeviMessagingService.onRegistered, every time.
        FirebaseMessaging.getInstance().register()
        DeviMessagingService.installationId.filterNotNull().collectLatest { client.register(it) }
    }
}

internal fun signInRequest(config: AuthorizationServiceConfiguration): AuthorizationRequest =
    AuthorizationRequest.Builder(
            config,
            CLIENT_ID,
            ResponseTypeValues.CODE,
            "org.vorkinn.devi:/oauth2redirect".toUri(),
            // offline_access asks for a refresh token, so reconnecting still works once the access token has expired.
        )
        .setScopes("openid", "offline_access")
        .build()

/** The access token, refreshed first if it has expired. Null if that fails. */
internal suspend fun AuthState.freshAccessToken(authService: AuthorizationService): String? =
    suspendCancellableCoroutine { continuation ->
        performActionWithFreshTokens(authService) { accessToken, _, _ -> continuation.resume(accessToken) }
    }

@Preview
@Composable
private fun AppAndroidPreview() {
    PullRequestList(emptyList())
}
