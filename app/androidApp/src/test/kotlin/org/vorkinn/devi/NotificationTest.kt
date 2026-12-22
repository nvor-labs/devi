package org.vorkinn.devi

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import com.google.firebase.messaging.RemoteMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.runner.RunWith
import org.robolectric.Robolectric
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
    fun `a question has a button for each choice, which opens the app with that answer`() {
        showNotification(context, senderMessage("7") + ("choices" to """["Approve","No, \"wait\""]"""))

        val actions = shown().single().actions
        assertEquals(listOf("Approve", "No, \"wait\""), actions.map { "${it.title}" })
        val opened = actions.map { shadowOf(it.actionIntent).savedIntent }
        assertEquals(setOf(MainActivity::class.java.name), opened.map { it.component?.className }.toSet())
        assertEquals(
            listOf(Destination.Answer("7", "Approve"), Destination.Answer("7", "No, \"wait\"")),
            opened.map { it.destination },
        )
        // Or Android would hand both buttons the same one.
        assertEquals(2, actions.map { it.actionIntent }.toSet().size)
    }

    @Test
    fun `choices this version can't read show the notification without buttons`() {
        listOf("Approve", "{}", """["Approve", 1]""", "[]").forEachIndexed { index, choices ->
            showNotification(context, senderMessage("$index") + ("choices" to choices))
        }

        assertEquals(4, shown().size)
        assertEquals(emptyList(), shown().flatMap { it.actions?.toList().orEmpty() })
    }

    @Test
    fun `an answer isn't given again when the app is opened from the recent apps`() {
        val again = answerIntent(context, "7", "Approve").addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertEquals(Destination.Alerts, again.destination)
    }

    @Test
    fun `a message without the fields, or with a link which isn't a web page, shows nothing`() {
        showNotification(context, emptyMap())
        showNotification(context, message("Checks failed", "file:///etc/hosts"))

        assertEquals(0, shown().size)
    }

    /** What the server sends to have the notification which [message] showed taken down. */
    private fun dismissal(message: Map<String, String>) = message - "title" - "body" + ("dismissed" to "true")

    private fun texts() = shown().map { it.extras.getString(Notification.EXTRA_TEXT) }.toSet()

    @Test
    fun `a dismissal takes down the pull request's notification, and no other`() {
        onMessage(context, message("Checks failed"))
        onMessage(context, message("Ready to merge", "https://github.com/nvor-labs/devi/pull/2"))

        onMessage(context, dismissal(message("Checks failed")))

        assertEquals("Ready to merge", shown().single().extras.getString(Notification.EXTRA_TITLE))
    }

    @Test
    fun `a dismissal takes down a container's, and one of a sender's`() {
        onMessage(context, containerMessage("caddy"))
        onMessage(context, containerMessage("sonarr"))
        onMessage(context, senderMessage("1"))
        onMessage(context, senderMessage("2") + ("body" to "Still full"))

        onMessage(context, dismissal(containerMessage("caddy")))
        onMessage(context, dismissal(senderMessage("1")))

        assertEquals(setOf("sonarr on nikolai-server", "Still full"), texts())
    }

    @Test
    fun `a dismissal of what isn't shown, or of nothing this version knows, does nothing`() {
        onMessage(context, message("Checks failed"))

        onMessage(context, dismissal(message("Checks failed", "https://github.com/nvor-labs/devi/pull/2")))
        onMessage(context, mapOf("dismissed" to "true"))
        onMessage(context, mapOf("dismissed" to "true", "title" to "Something new", "body" to "From a later server"))

        assertEquals(setOf("devi#1: Add webhooks"), texts())
    }

    @Test
    fun `a version from before dismissals shows nothing for one`() {
        showNotification(context, dismissal(message("Checks failed")))

        assertEquals(0, shown().size)
    }

    @Test
    fun `the service shows and takes down what Firebase hands it`() {
        val service = Robolectric.setupService(DeviMessagingService::class.java)
        fun received(data: Map<String, String>) =
            service.onMessageReceived(RemoteMessage.Builder("devi").setData(data).build())

        received(message("Checks failed"))
        assertEquals(1, shown().size)
        received(dismissal(message("Checks failed")))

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
