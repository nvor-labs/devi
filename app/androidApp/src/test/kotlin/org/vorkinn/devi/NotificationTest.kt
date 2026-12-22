package org.vorkinn.devi

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
class NotificationTest {

    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun message(title: String, url: String = "https://github.com/nvor-labs/devi/pull/1") =
        mapOf("title" to title, "body" to "devi#1: Add webhooks", "url" to url)

    private fun shown() = shadowOf(manager).allNotifications

    @Test
    fun `shows what the server sent, and opens the pull request when tapped`() {
        showNotification(context, message("Checks failed"))

        val notification = shown().single()
        assertEquals("Checks failed", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("devi#1: Add webhooks", notification.extras.getString(Notification.EXTRA_TEXT))
        val opens = shadowOf(notification.contentIntent).savedIntent
        assertEquals(Intent.ACTION_VIEW, opens.action)
        assertEquals("https://github.com/nvor-labs/devi/pull/1", opens.dataString)
        assertEquals("pull-requests", manager.notificationChannels.single().id)
    }

    @Test
    fun `newer news about a pull request replaces the older`() {
        showNotification(context, message("Checks failed"))
        showNotification(context, message("Ready to merge"))
        showNotification(context, message("Checks failed", "https://github.com/nvor-labs/devi/pull/2"))

        assertEquals(2, shown().size)
    }

    @Test
    fun `a message without the fields, or with a link which isn't a web page, shows nothing`() {
        showNotification(context, emptyMap())
        showNotification(context, message("Checks failed", "file:///etc/hosts"))

        assertEquals(0, shown().size)
    }

    @Test
    fun `Firebase hands messages and installation IDs to the app`() {
        val events = Intent("com.google.firebase.MESSAGING_EVENT").setPackage(context.packageName)
        val services = context.packageManager.queryIntentServices(events, 0).map { it.serviceInfo.name }

        assertEquals(DeviMessagingService::class.java.name, services.first())
        val application = context.packageManager.getApplicationInfo(context.packageName, 128)
        assertEquals(true, application.metaData.getBoolean("firebase_messaging_installation_id_enabled"))
    }
}
