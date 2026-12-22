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
 * @param answered told of one which the user has just answered
 * @param dismiss has the phones take down what they show of one
 * @param push sends one to the phones
 */
class NotificationCentre(
    file: Path?,
    private val clock: Clock = Clock.System,
    private val answered: (SentNotification) -> Unit = {},
    private val dismiss: (SentNotification) -> Unit = {},
    private val push: (SentNotification) -> Unit = {},
) {
    private val file = JsonFile(file, SentNotification.serializer())
    private val mutex = Mutex()
    private val queue = Channel<suspend () -> Unit>(Channel.UNLIMITED)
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

    /** Takes out every one which [matches], and has the phones take them down. Returns them once the rest is saved. */
    suspend fun remove(matches: (SentNotification) -> Boolean): List<SentNotification> = mutex.withLock {
        val (removed, kept) = latest.value.partition(matches)
        if (removed.isEmpty()) return@withLock removed
        latest.value = kept
        withContext(Dispatchers.IO) { file.write(kept) }
        removed.distinctBy { it.shown }.forEach(dismiss)
        removed
    }

    /**
     * Keeps [choice] as the answer to the one with this [id], tells of it and has the phones take the question down.
     * The first answer stands.
     */
    suspend fun answer(id: String, choice: String): AnswerResult = mutex.withLock {
        val asked = latest.value.find { it.id == id }
        when {
            asked == null || choice !in asked.notification.choices -> AnswerResult.GONE
            asked.answer != null -> AnswerResult.ANSWERED_BEFORE
            else -> {
                val kept = asked.copy(answer = Answer(choice, clock.now()))
                val changed = latest.value.map { if (it.id == id) kept else it }
                latest.value = changed
                withContext(Dispatchers.IO) { file.write(changed) }
                answered(kept)
                dismiss(kept)
                AnswerResult.TAKEN
            }
        }
    }

    /**
     * Removes what [sender] sent and this keeps under [id]. Returns whether there was one: not if it's another sender's
     * or about something else.
     */
    suspend fun cancel(sender: String, id: String): Boolean = remove {
        it.id == id && (it.notification.subject as? Subject.Sender)?.name == sender
    }
        .isNotEmpty()

    /** Has [run] add it, for whoever can't wait. */
    fun send(notification: Notification) {
        queue.trySend { add(notification) }
    }

    /** Has [run] remove those about a subject which [matches], after what was sent before. */
    fun clear(matches: (Subject) -> Boolean) {
        queue.trySend { remove { matches(it.notification.subject) } }
    }

    suspend fun run() {
        for (work in queue) work()
    }
}

/**
 * What the phone shows it as. A newer one about the same pull request or container replaces the older there, so they
 * are one, while each of a sender's is its own.
 */
private val SentNotification.shown: Any
    get() = if (notification.subject is Subject.Sender) id else notification.subject
