package org.vorkinn.devi.notifications

import java.nio.file.Path
import java.util.UUID
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_NOTIFICATIONS = 100

/**
 * Where every notification goes, whatever it's about: it's added to the list in the app, then pushed. The latest are
 * kept in [file] as [JsonFile] describes.
 *
 * @param push sends one to the phones
 */
class NotificationCentre(
    file: Path?,
    private val clock: Clock = Clock.System,
    private val push: (SentNotification) -> Unit = {},
) {
    private val file = JsonFile(file, SentNotification.serializer())
    private val mutex = Mutex()
    private val queue = Channel<Notification>(Channel.UNLIMITED)
    private val latest = MutableStateFlow(this.file.read())

    /** Newest first. */
    val notifications: StateFlow<List<SentNotification>> = latest.asStateFlow()

    /** Returns once it's saved. */
    suspend fun add(notification: Notification): SentNotification = mutex.withLock {
        val sent = SentNotification(UUID.randomUUID().toString(), clock.now(), notification)
        val changed = (listOf(sent) + latest.value).take(MAX_NOTIFICATIONS)
        latest.value = changed
        withContext(Dispatchers.IO) { file.write(changed) }
        push(sent)
        sent
    }

    /** Has [run] add it, for whoever can't wait. */
    fun send(notification: Notification) {
        queue.trySend(notification)
    }

    suspend fun run() {
        for (notification in queue) add(notification)
    }
}
