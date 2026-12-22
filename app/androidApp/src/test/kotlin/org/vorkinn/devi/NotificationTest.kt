package org.vorkinn.devi

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.vorkinn.devi.devices.DeviceEnvironment

@RunWith(RobolectricTestRunner::class)
class NotificationTest {

    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)

    private fun message(title: String, url: String = "https://github.com/nvor-labs/devi/pull/1") =
        mapOf("title" to title, "body" to "devi#1: Add webhooks", "url" to url)

    private fun containerMessage(name: String) =
        mapOf(
            "title" to "Container unhealthy",
            "body" to "$name on nikolai-server",
            "environment" to "DEV",
            "host" to "nikolai-server",
            "container" to name,
        )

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
    fun `shows which container is unhealthy, and opens the app on its environment when tapped`() {
        showNotification(context, containerMessage("caddy"))

        val notification = shown().single()
        assertEquals("caddy on nikolai-server", notification.extras.getString(Notification.EXTRA_TEXT))
        val opens = shadowOf(notification.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, opens.component?.className)
        assertEquals(Destination.Containers(DeviceEnvironment.DEV), opens.destination)
        assertEquals("containers", manager.notificationChannels.single().id)
    }

    @Test
    fun `each container has a notification of its own`() {
        showNotification(context, containerMessage("caddy"))
        showNotification(context, containerMessage("caddy"))
        showNotification(context, containerMessage("sonarr"))

        assertEquals(2, shown().size)
    }

    @Test
    fun `only the intent of a container's notification asks for an environment this version knows`() {
        assertNull(Intent(Intent.ACTION_MAIN).destination)
        assertNull(containersIntent(context, "STAGING").destination)
    }

    private fun senderMessage(id: String, sender: String = "backup", link: String? = null) =
        mapOf("title" to "Backup failed", "body" to "Disk full", "id" to id, "sender" to sender) +
            listOfNotNull(link?.let { "link" to it })

    @Test
    fun `a sender's notification opens its link when tapped`() {
        showNotification(context, senderMessage("1", link = "https://backup.vorkinn.org"))

        val notification = shown().single()
        assertEquals("Backup failed", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Disk full", notification.extras.getString(Notification.EXTRA_TEXT))
        val opens = shadowOf(notification.contentIntent).savedIntent
        assertEquals(Intent.ACTION_VIEW, opens.action)
        assertEquals("https://backup.vorkinn.org", opens.dataString)
    }

    @Test
    fun `without a link to a web page, a sender's notification opens the alerts`() {
        listOf(null, "file:///etc/hosts").forEachIndexed { index, link ->
            showNotification(context, senderMessage("$index", link = link))
        }

        assertEquals(2, shown().size)
        shown().forEach { notification ->
            val opens = shadowOf(notification.contentIntent).savedIntent
            assertEquals(MainActivity::class.java.name, opens.component?.className)
            assertEquals(Destination.Alerts, opens.destination)
        }
    }

    @Test
    fun `each of a sender's messages has a notification of its own, on the sender's channel`() {
        showNotification(context, senderMessage("1"))
        showNotification(context, senderMessage("2"))
        showNotification(context, senderMessage("3", sender = "containers"))

        assertEquals(3, shown().size)
        assertEquals(
            mapOf("sender/backup" to "backup", "sender/containers" to "containers"),
            manager.notificationChannels.associate { it.id to it.name.toString() },
        )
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
