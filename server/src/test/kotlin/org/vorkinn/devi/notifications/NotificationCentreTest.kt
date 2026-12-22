package org.vorkinn.devi.notifications

import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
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
    private val dismissed = mutableListOf<SentNotification>()

    private val backup =
        Notification("Backup failed", "Disk full", Subject.Sender("backup", "https://backup.vorkinn.org"))
    private val checks = Notification("Checks failed", "devi#1", Subject.PullRequest("https://example.com/1"))

    private val answered = mutableListOf<SentNotification>()
    private val question = backup.copy(title = "Deploy?", choices = listOf("Approve", "Deny"))

    private fun centre() =
        NotificationCentre(file, clock, answered = { answered += it }, dismiss = { dismissed += it }) { pushed += it }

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

    @Test
    fun `a removed notification leaves the list and the file, and is dismissed`() = runBlocking {
        val centre = centre()
        val kept = centre.add(backup)
        val gone = centre.add(checks)

        val removed = centre.remove { it.id == gone.id }

        assertEquals(listOf(gone), removed)
        assertEquals(listOf(kept), centre.notifications.value)
        assertEquals(listOf(kept), centre().notifications.value)
        assertEquals(listOf(gone), dismissed)
    }

    @Test
    fun `several about one pull request are dismissed once, and a sender's each by itself`() = runBlocking {
        val centre = centre()
        repeat(2) { centre.add(checks.copy(title = "$it")) }
        val backups = List(2) { centre.add(backup) }

        centre.remove { true }

        assertEquals(emptyList(), centre.notifications.value)
        assertEquals(3, dismissed.size)
        assertEquals(1, dismissed.count { it.notification.subject == checks.subject })
        assertEquals(backups.toSet(), dismissed.filter { it.notification.subject == backup.subject }.toSet())
    }

    @Test
    fun `removing nothing saves and dismisses nothing`() = runBlocking {
        val centre = centre()
        centre.add(backup)
        val before = centre.notifications.value
        // Saving would bring it back.
        file.deleteExisting()

        val removed = centre.remove { false }

        assertEquals(emptyList(), removed)
        assertSame(before, centre.notifications.value)
        assertFalse(file.exists())
        assertEquals(emptyList(), dismissed)
    }

    @Test
    fun `a sender cancels its own by the ID, and no one else's`() = runBlocking {
        val centre = centre()
        val first = centre.add(backup)
        val second = centre.add(backup)
        val pullRequest = centre.add(checks)

        assertEquals(false, centre.cancel("sonarr", first.id))
        assertEquals(false, centre.cancel("backup", pullRequest.id))
        assertEquals(false, centre.cancel("backup", "no-such-id"))
        assertEquals(true, centre.cancel("backup", first.id))
        assertEquals(false, centre.cancel("backup", first.id))

        assertEquals(listOf(pullRequest, second), centre.notifications.value)
        assertEquals(listOf(first), dismissed)
    }

    @Test
    fun `an answer is kept with the notification, told of, and takes it down on the phones`() = runBlocking {
        val centre = centre()
        val asked = centre.add(question)

        val result = centre.answer(asked.id, "Approve")

        val kept = asked.copy(answer = Answer("Approve", now))
        assertEquals(AnswerResult.TAKEN, result)
        assertEquals(listOf(kept), centre.notifications.value)
        assertEquals(listOf(kept), centre().notifications.value)
        assertEquals(listOf(kept), answered)
        assertEquals(listOf(kept), dismissed)
    }

    @Test
    fun `the first answer is final`() = runBlocking {
        val centre = centre()
        val asked = centre.add(question)
        centre.answer(asked.id, "Approve")

        val result = centre.answer(asked.id, "Deny")

        assertEquals(AnswerResult.ANSWERED_BEFORE, result)
        assertEquals("Approve", centre.notifications.value.single().answer?.choice)
        assertEquals(1, answered.size)
    }

    @Test
    fun `what isn't there, wasn't asked or wasn't offered can't be answered`() = runBlocking {
        val centre = centre()
        val asked = centre.add(question)
        val plain = centre.add(backup)

        val results =
            listOf("no-such-id" to "Approve", plain.id to "Approve", asked.id to "Maybe").map { (id, choice) ->
                centre.answer(id, choice)
            }

        assertEquals(List(3) { AnswerResult.GONE }, results)
        assertEquals(emptyList(), answered)
        assertEquals(listOf(plain, asked), centre.notifications.value)
    }

    @Test
    fun `what is cleared after it was sent doesn't come back`() = runBlocking {
        val centre = centre()
        val job = launch { centre.run() }

        centre.send(checks)
        centre.clear { it == checks.subject }
        centre.send(backup)

        withTimeout(10.seconds) { centre.notifications.first { list -> list.any { it.notification == backup } } }
        assertEquals(listOf("Backup failed"), centre.titles())
        job.cancelAndJoin()
    }
}
