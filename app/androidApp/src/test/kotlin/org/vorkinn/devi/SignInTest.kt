package org.vorkinn.devi

import android.content.Intent
import androidx.core.net.toUri
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.RedirectUriReceiverActivity
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class SignInTest {

    private val request = signInRequest(
        AuthorizationServiceConfiguration(
            "https://id.example.com/authorize".toUri(),
            "https://id.example.com/token".toUri(),
        ),
    )

    @Test
    fun `asks for a code for this client`() {
        assertEquals("e319f492-918e-4955-b597-f61f1eb845a8", request.clientId)
        assertEquals("code", request.responseType)
        assertEquals("openid", request.scope)
    }

    @Test
    fun `the browser's redirect comes back to the app`() {
        val redirect = Intent(Intent.ACTION_VIEW, request.redirectUri).addCategory(Intent.CATEGORY_BROWSABLE)

        val handlers = RuntimeEnvironment.getApplication().packageManager.queryIntentActivities(redirect, 0)

        assertEquals(listOf(RedirectUriReceiverActivity::class.java.name), handlers.map { it.activityInfo.name })
    }
}
