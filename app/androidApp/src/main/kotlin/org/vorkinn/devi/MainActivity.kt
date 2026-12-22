package org.vorkinn.devi

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Surface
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

private const val ISSUER = "https://id.vorkinn.org"
private const val CLIENT_ID = "e319f492-918e-4955-b597-f61f1eb845a8"

class MainActivity : ComponentActivity() {
    private lateinit var authService: AuthorizationService
    private var authState by mutableStateOf<AuthState?>(null)

    /** What the tapped notification leads to, until the UI shows it. */
    private var destination by mutableStateOf<Destination?>(null)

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
        // Light icons in the status bar when the phone is dark and dark ones when it's light, as DeviTheme's top bar
        // behind them is.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        authService = AuthorizationService(this)
        // The intent stays the same when Android brings the activity back.
        if (savedInstanceState == null) destination = intent.destination

        AuthorizationServiceConfiguration.fetchFromIssuer(ISSUER.toUri()) { config, _ ->
            loginLauncher.launch(authService.getAuthorizationRequestIntent(signInRequest(config!!)))
        }
        setContent {
            DeviTheme {
                val state = authState
                if (state == null) {
                    LoggingInScreen()
                } else {
                    val client = remember(state) { DeviClient({ state.freshAccessToken(authService) }) }
                    App(client, destination = destination, onDestinationShow = { destination = null })
                    Notifications(client)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.destination?.let { destination = it }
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
        DeviMessagingService.installationId.filterNotNull().collectLatest { client.notifications.register(it) }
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
    DeviTheme { Surface { PullRequestList(emptyList()) } }
}
