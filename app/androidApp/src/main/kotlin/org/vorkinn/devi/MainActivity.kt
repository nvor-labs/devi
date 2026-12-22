package org.vorkinn.devi

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import androidx.core.net.toUri

private const val ISSUER = "https://id.vorkinn.org"
private const val CLIENT_ID = "e319f492-918e-4955-b597-f61f1eb845a8"

class MainActivity : ComponentActivity() {
    private lateinit var authService: AuthorizationService
    private var accessToken by mutableStateOf<String?>(null)

    private val loginLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val response = AuthorizationResponse.fromIntent(result.data!!)
        authService.performTokenRequest(response!!.createTokenExchangeRequest()) { tokens, _ ->
            accessToken = tokens?.accessToken
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        authService = AuthorizationService(this)

        AuthorizationServiceConfiguration.fetchFromIssuer(ISSUER.toUri()) { config, _ ->
            loginLauncher.launch(authService.getAuthorizationRequestIntent(signInRequest(config!!)))
        }
        setContent {
            val token = accessToken
            if (token == null) {
                Text("Logging in…")
            } else {
                val client = remember(token) { DeviClient(accessToken = token) }
                App(client)
            }
        }
    }
}

internal fun signInRequest(config: AuthorizationServiceConfiguration): AuthorizationRequest =
    AuthorizationRequest.Builder(
        config, CLIENT_ID, ResponseTypeValues.CODE,
        "org.vorkinn.devi:/oauth2redirect".toUri(),
    ).setScopes("openid").build()

@Preview
@Composable
fun AppAndroidPreview() {
    PullRequestList(emptyList())
}
