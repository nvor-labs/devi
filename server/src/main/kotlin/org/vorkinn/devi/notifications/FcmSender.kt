package org.vorkinn.devi.notifications

import com.google.auth.oauth2.ServiceAccountCredentials
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.util.Base64
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.slf4j.LoggerFactory

private const val SCOPE = "https://www.googleapis.com/auth/firebase.messaging"

private val REQUEST_TIMEOUT = 30.seconds

/** FCM takes 4096 bytes and doesn't say how it counts them, so this leaves some room. */
private const val MAX_DATA_BYTES = 4000

private const val MAX_TITLE_LENGTH = 200

/**
 * Sends notifications to every installation through Firebase Cloud Messaging, and dismissals of them, one after
 * another, apart from whoever asks for them.
 *
 * @param serviceAccount the JSON key of a Google service account which may send messages, in base64
 */
class FcmSender(
    serviceAccount: String,
    private val installations: Installations,
    private val url: String = "https://fcm.googleapis.com",
) {
    /** @param dismissed whether the phones are to take down what they show of it, rather than to show it */
    private class Message(val notification: SentNotification, val dismissed: Boolean)

    private val log = LoggerFactory.getLogger(FcmSender::class.java)
    private val queue = Channel<Message>(Channel.UNLIMITED)
    private val credentials =
        ServiceAccountCredentials.fromStream(Base64.getDecoder().decode(serviceAccount.trim()).inputStream())
            .createScoped(SCOPE) as ServiceAccountCredentials

    fun send(notification: SentNotification) {
        queue.trySend(Message(notification, dismissed = false))
    }

    /** Has the phones take down what they show of it. */
    fun dismiss(notification: SentNotification) {
        queue.trySend(Message(notification, dismissed = true))
    }

    suspend fun run() {
        HttpClient(CIO) {
                install(HttpTimeout) { requestTimeoutMillis = REQUEST_TIMEOUT.inWholeMilliseconds }
            }
            .use { client ->
                for (message in queue) {
                    installations.all().forEach { id -> send(client, id, message) }
                }
            }
    }

    @Suppress("TooGenericExceptionCaught") // Nothing may end the loop which sends the rest.
    private suspend fun send(client: HttpClient, id: String, message: Message) {
        try {
            val token =
                withContext(Dispatchers.IO) {
                    credentials.refreshIfExpired()
                    checkNotNull(credentials.accessToken).tokenValue
                }
            val response =
                client.post("$url/v1/projects/${credentials.projectId}/messages:send") {
                    bearerAuth(token)
                    contentType(ContentType.Application.Json)
                    setBody(body(id, message))
                }
            if (!response.status.isSuccess()) failed(response, id)
        } catch (e: Exception) {
            // Whatever went wrong, the next one still has to be sent. A lost connection can look like a cancellation,
            // so only stop if it's this coroutine which has been cancelled.
            currentCoroutineContext().ensureActive()
            log.error("Couldn't send a notification", e)
        }
    }

    private suspend fun failed(response: HttpResponse, id: String) {
        val body = response.bodyAsText()
        // Only this says the installation has gone. A 404 alone also means a wrong project, say.
        if ("\"UNREGISTERED\"" in body) {
            installations.remove(id)
        } else {
            log.error("FCM refused a notification with {}: {}", response.status, body)
        }
    }

    /** A data message, so that the app builds the notification itself, or takes it down. */
    private fun body(id: String, message: Message) = buildJsonObject {
        putJsonObject("message") {
            put("fid", id)
            // A dismissal shows nothing, and FCM lowers the priority of an app whose high priority messages don't.
            putJsonObject("android") { put("priority", if (message.dismissed) "NORMAL" else "HIGH") }
            put("data", if (message.dismissed) dismissal(message.notification) else data(message.notification))
        }
    }
        .toString()
}

/** Shortened if it's more than FCM takes. The app's own list has all of it. */
private fun data(sent: SentNotification): JsonObject {
    val title = sent.notification.title.shortened(MAX_TITLE_LENGTH)
    val body = sent.notification.body
    val whole = data(sent, title, body)
    if (whole.fits()) return whole
    // The longest which fits, found by halving what it can be.
    var fits = 0
    var tooLong = body.length
    while (tooLong - fits > 1) {
        val length = (fits + tooLong) / 2
        if (data(sent, title, body.shortened(length)).fits()) fits = length else tooLong = length
    }
    return data(sent, title, body.shortened(fits))
}

private fun JsonObject.fits() = toString().toByteArray().size <= MAX_DATA_BYTES

private fun data(sent: SentNotification, title: String, body: String) = buildJsonObject {
    put("title", title)
    put("body", body)
    // FCM's data is text only, so the list goes as JSON.
    val choices = sent.notification.choices
    if (choices.isNotEmpty()) put("choices", JsonArray(choices.map(::JsonPrimitive)).toString())
    subject(sent)
}

/** Without a title or a text, so a version of the app from before dismissals shows nothing for it. */
private fun dismissal(sent: SentNotification) = buildJsonObject {
    put("dismissed", "true")
    subject(sent)
}

/** What it's about, by which the app tells which of its notifications it is. */
private fun JsonObjectBuilder.subject(sent: SentNotification) {
    when (val subject = sent.notification.subject) {
        is Subject.PullRequest -> put("url", subject.url)
        is Subject.Container -> {
            put("environment", subject.environment.name)
            put("host", subject.host)
            put("container", subject.name)
        }
        // No url, which versions of the app from before there were senders take for a pull request's.
        is Subject.Sender -> {
            put("id", sent.id)
            put("sender", subject.name)
            subject.link?.let { put("link", it) }
        }
    }
}

/** At most [length] characters and an ellipsis, without half a surrogate pair. */
private fun String.shortened(length: Int): String {
    if (this.length <= length) return this
    val end = if (length > 0 && this[length - 1].isHighSurrogate()) length - 1 else length
    return take(end) + "…"
}
