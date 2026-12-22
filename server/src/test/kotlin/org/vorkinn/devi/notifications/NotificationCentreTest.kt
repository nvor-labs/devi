package org.vorkinn.devi.notifications

import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.vorkinn.devi.devices.DeviceEnvironment

class NotificationCentreTest {

    private val now = Instant.parse("2026-12-22T12:00:00Z")
    private val clock =
        object : Clock {
            override fun now() = now
        }
    private val file = createTempDirectory().resolve("notifications.json")
    private val pushed = mutableListOf<SentNotification>()

    private val backup =
        Notification("Backup failed", "Disk full", Subject.Sender("backup", "https://backup.vorkinn.org"))

    private fun centre() = NotificationCentre(file, clock) { pushed += it }

    private fun NotificationCentre.titles() = notifications.value.map { it.notification.title }

    @Test
    fun `a notification is listed with its time, and pushed`() = runBlocking {
        val centre = centre()

        val sent = centre.add(backup)

        assertEquals(backup, sent.notification)
        assertEquals(now, sent.sentAt)
        assertEquals(listOf(sent), centre.notifications.value)
        assertEquals(listOf(sent), pushed)
    }

    @Test
    fun `it's already saved when it's pushed`() = runBlocking {
        lateinit var saved: List<SentNotification>
        val centre = NotificationCentre(file, clock) { saved = NotificationCentre(file).notifications.value }

        val sent = centre.add(backup)

        assertEquals(listOf(sent), saved)
    }

    @Test
    fun `the newest comes first, and each has an ID of its own`() = runBlocking {
        val centre = centre()

        val first = centre.add(backup)
        val second = centre.add(backup)

        assertEquals(listOf(second, first), centre.notifications.value)
        assertEquals(2, setOf(first.id, second.id).size)
    }

    @Test
    fun `every kind survives a restart`() = runBlocking {
        val centre = centre()
        centre.add(backup)
        centre.add(Notification("Checks failed", "devi#1", Subject.PullRequest("https://example.com/1")))
        centre.add(Notification("Unhealthy", "caddy", Subject.Container(DeviceEnvironment.DEV, "server", "caddy")))

        assertEquals(centre.notifications.value, centre().notifications.value)
    }

    @Test
    fun `only the newest hundred are kept`() = runBlocking {
        val centre = centre()

        repeat(101) { centre.add(backup.copy(title = "$it")) }

        assertEquals((100 downTo 1).map { "$it" }, centre.titles())
        assertEquals((100 downTo 1).map { "$it" }, centre().titles())
    }

    @Test
    fun `an unreadable file starts an empty list`() {
        file.writeText("not json")

        assertEquals(emptyList(), centre().notifications.value)
    }

    @Test
    fun `one which can't be saved is still listed and pushed`() = runBlocking {
        file.writeText("a file where the directory should be")
        val centre = NotificationCentre(file.resolve("notifications.json"), clock) { pushed += it }

        val sent = centre.add(backup)

        assertEquals(listOf(sent), centre.notifications.value)
        assertEquals(listOf(sent), pushed)
    }

    @Test
    fun `whoever can't wait has theirs added in order`() = runBlocking {
        val centre = centre()
        val job = launch { centre.run() }

        listOf("first", "second", "third").forEach { centre.send(backup.copy(title = it)) }

        withTimeout(10.seconds) { centre.notifications.first { it.size == 3 } }
        assertEquals(listOf("third", "second", "first"), centre.titles())
        job.cancelAndJoin()
    }
}
