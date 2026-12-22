package org.vorkinn.devi

import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.openid.appauth.AppAuthConfiguration
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.GrantTypeValues
import net.openid.appauth.RedirectUriReceiverActivity
import net.openid.appauth.TokenRequest
import net.openid.appauth.TokenResponse
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SignInTest {

    private val request =
        signInRequest(
            AuthorizationServiceConfiguration(
                "https://id.example.com/authorize".toUri(),
                "https://id.example.com/token".toUri(),
            )
        )

    @Test
    fun `asks for a code for this client`() {
        assertEquals("e319f492-918e-4955-b597-f61f1eb845a8", request.clientId)
        assertEquals("code", request.responseType)
        // offline_access asks for the refresh token which later access tokens are fetched with.
        assertEquals("openid offline_access", request.scope)
    }

    @Test
    fun `the browser's redirect comes back to the app`() {
        val redirect = Intent(Intent.ACTION_VIEW, request.redirectUri).addCategory(Intent.CATEGORY_BROWSABLE)

        val handlers = RuntimeEnvironment.getApplication().packageManager.queryIntentActivities(redirect, 0)

        assertEquals(listOf(RedirectUriReceiverActivity::class.java.name), handlers.map { it.activityInfo.name })
    }

    @Test
    fun `an expired access token is exchanged for a new one`() {
        val tokenRequest = ByteArrayOutputStream()
        val authService =
            AuthorizationService(
                RuntimeEnvironment.getApplication(),
                AppAuthConfiguration.Builder()
                    .setConnectionBuilder { uri ->
                        respondingWith(uri, """{"access_token":"new-token","token_type":"Bearer"}""", tokenRequest)
                    }
                    .build(),
            )
        val state = AuthState(AuthorizationResponse.Builder(request).setAuthorizationCode("code").build(), null)
        state.update(
            TokenResponse.Builder(
                    TokenRequest.Builder(request.configuration, request.clientId)
                        .setGrantType(GrantTypeValues.REFRESH_TOKEN)
                        .setRefreshToken("refresh-token")
                        .build()
                )
                .setAccessToken("old-token")
                .setAccessTokenExpirationTime(0)
                .setRefreshToken("refresh-token")
                .build(),
            null,
        )
        var accessToken: String? = null

        CoroutineScope(Dispatchers.Unconfined).launch { accessToken = state.freshAccessToken(authService) }
        val deadline = TimeSource.Monotonic.markNow() + 10.seconds
        while (accessToken == null && deadline.hasNotPassedNow()) {
            // AppAuth makes the request on a background thread and answers on the main one.
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }

        assertEquals("new-token", accessToken)
        assertContains(tokenRequest.toString(), "grant_type=refresh_token")
    }

    private fun respondingWith(uri: Uri, body: String, request: OutputStream) =
        object : HttpURLConnection(URL(uri.toString())) {
            override fun getOutputStream() = request

            override fun getInputStream() = body.byteInputStream()

            override fun getResponseCode() = HTTP_OK

            override fun connect() = Unit

            override fun disconnect() = Unit

            override fun usingProxy() = false
        }
}
