package org.vorkinn.devi.notifications

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.ApplicationRequest
import io.ktor.server.request.header
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.post
import io.ktor.utils.io.readBuffer
import java.net.URI
import java.net.URISyntaxException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What ntfy allows as a topic. */
private val NAME = Regex("[A-Za-z0-9_-]{1,64}")

/** The title and the message together. */
private const val MAX_TEXT_BYTES = 4 * 1024

/** JSON takes more than what's in it. */
private const val MAX_BODY_BYTES = 4 * MAX_TEXT_BYTES

/** A longer one leaves no room for the message on its way to the phone. */
private const val MAX_LINK_LENGTH = 1000

/** As many as Android shows as buttons. */
private const val MAX_CHOICES = 3

/** What fits on a button. */
private const val MAX_CHOICE_LENGTH = 40

/** Why a notification isn't taken. */
private class Refusal(val status: HttpStatusCode, val reason: String)

/**
 * Takes notifications from other apps at /notify, in the format of ntfy (https://docs.ntfy.sh/publish), so that those
 * which know ntfy need nothing more. What ntfy can do besides a title, a message and a link is ignored.
 *
 * Beyond ntfy, a notification can have choices for the user to answer with, in a Choices header with commas between
 * them or a JSON list. ntfy's own actions are something else: what the phone does by itself when one is tapped.
 *
 * It's either a POST to /notify/{sender}, or one of JSON to /notify, whose topic is the sender. The answer has the ID
 * the notification is kept under, which a DELETE to /notify/{sender}/{id} cancels it by, as ntfy deletes one.
 *
 * It asks for no token, so whoever can reach it can send, under any name. It mustn't be on a port which Caddy serves.
 */
fun Route.notify(
    limit: RateLimit,
    send: suspend (Notification) -> SentNotification,
    cancel: suspend (sender: String, id: String) -> Boolean,
) {
    suspend fun ApplicationCall.take(sender: String, body: String, json: JsonObject?) {
        val choices = choices(request, json)
        val notification = notification(sender, request, body, json)?.copy(choices = choices.orEmpty())
        val refusal =
            when {
                choices == null -> BAD_CHOICES
                notification == null -> EMPTY
                !NAME.matches(sender) -> BAD_NAME
                notification.textBytes() > MAX_TEXT_BYTES -> TOO_LARGE
                !limit.allows(sender) -> TOO_MANY
                else -> null
            }
        if (refusal != null || notification == null) return refuse(refusal ?: EMPTY)
        val sent = send(notification)
        val answer = buildJsonObject {
            put("id", sent.id)
            put("event", "message")
            put("topic", sender)
            put("title", notification.title)
            put("message", notification.body)
        }
        respondText(answer.toString(), ContentType.Application.Json)
    }

    post("/notify/{sender}") {
        val sender = call.parameters["sender"].orEmpty()
        val body = call.body() ?: return@post call.refuse(TOO_LARGE)
        call.take(sender, body, json = null)
    }

    // Not held to the limit, which is on what reaches the phone: this only takes away.
    delete("/notify/{sender}/{id}") {
        val sender = call.parameters["sender"].orEmpty()
        val id = call.parameters["id"].orEmpty()
        if (!cancel(sender, id)) return@delete call.refuse(NOT_THERE)
        val answer = buildJsonObject {
            put("id", id)
            put("event", "message_delete")
            put("topic", sender)
        }
        call.respondText(answer.toString(), ContentType.Application.Json)
    }

    // Beszel's library asks for the one with a slash.
    listOf("/notify", "/notify/").forEach { path ->
        post(path) {
            val body = call.body() ?: return@post call.refuse(TOO_LARGE)
            val json = jsonObject(body)
            val sender = json?.string("topic") ?: return@post call.refuse(NO_TOPIC)
            call.take(sender, body = "", json)
        }
    }
}

private val BAD_NAME = Refusal(HttpStatusCode.BadRequest, "A sender's name has up to 64 letters, digits, - and _")
private val TOO_LARGE = Refusal(HttpStatusCode.PayloadTooLarge, "More than $MAX_TEXT_BYTES bytes")
private val TOO_MANY = Refusal(HttpStatusCode.TooManyRequests, "Too many notifications")
private val EMPTY = Refusal(HttpStatusCode.BadRequest, "No title or message")
private val BAD_CHOICES =
    Refusal(
        HttpStatusCode.BadRequest,
        "Choices are up to $MAX_CHOICES different texts of up to $MAX_CHOICE_LENGTH characters",
    )
private val NOT_THERE = Refusal(HttpStatusCode.NotFound, "No such notification from this sender")
private val NO_TOPIC = Refusal(HttpStatusCode.BadRequest, "Not JSON with a topic")

private suspend fun ApplicationCall.refuse(refusal: Refusal) {
    val error = buildJsonObject {
        put("code", refusal.status.value * 100)
        put("http", refusal.status.value)
        put("error", refusal.reason)
    }
    respondText(error.toString(), ContentType.Application.Json, refusal.status)
}

/** Null if it's too large. */
private suspend fun ApplicationCall.body(): String? {
    val bytes = receiveChannel().readBuffer(MAX_BODY_BYTES + 1L).readByteArray()
    return if (bytes.size > MAX_BODY_BYTES) null else bytes.decodeToString()
}

/** Null if there's nothing in it. */
private fun notification(sender: String, request: ApplicationRequest, body: String, json: JsonObject?): Notification? {
    val title = json?.string("title") ?: request.parameter("title", "x-title", "t")
    val message = json?.string("message") ?: request.parameter("message", "x-message", "m") ?: body.trim()
    if (title == null && message.isEmpty()) return null
    val link = json?.string("click") ?: request.parameter("click", "x-click")
    return Notification(title ?: sender, message, Subject.Sender(sender, link?.takeIf(::canBeOpened)))
}

/** Empty if it asks nothing. Null if what it asks can't be shown as buttons. */
private fun choices(request: ApplicationRequest, json: JsonObject?): List<String>? {
    val choices =
        when (val listed = json?.get("choices")?.takeUnless { it is JsonNull }) {
            null -> request.parameter("choices", "x-choices")?.split(',')?.map { it.trim() }.orEmpty()
            is JsonArray -> listed.map { (it as? JsonPrimitive)?.takeIf { text -> text.isString }?.content?.trim() }
            // Not a list, which nothing below takes.
            else -> listOf(null)
        }
    val buttons =
        choices.size <= MAX_CHOICES &&
            choices.all { !it.isNullOrEmpty() && it.length <= MAX_CHOICE_LENGTH } &&
            choices.distinct().size == choices.size &&
            (choices.isNotEmpty() || json?.get("choices") !is JsonArray)
    return choices.filterNotNull().takeIf { buttons }
}

private fun Notification.textBytes() = title.toByteArray().size + body.toByteArray().size

private fun canBeOpened(link: String) =
    link.length <= MAX_LINK_LENGTH &&
        try {
            URI(link).run { scheme == "https" && host != null }
        } catch (ignored: URISyntaxException) {
            false
        }

/** What the headers have under any of [names], or else the query. Null if it's blank. */
private fun ApplicationRequest.parameter(vararg names: String): String? {
    val values =
        names.asSequence().mapNotNull { header(it)?.let(::utf8) } + names.asSequence().map { queryParameters[it] }
    return values.firstOrNull { !it.isNullOrBlank() }?.trim()
}

/** Headers arrive with a character for each byte, but apps send them in UTF-8. */
private fun utf8(header: String): String =
    try {
        val bytes = header.toByteArray(Charsets.ISO_8859_1)
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (ignored: CharacterCodingException) {
        header
    }

private fun jsonObject(body: String): JsonObject? =
    try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (ignored: SerializationException) {
        null
    }

private fun JsonObject.string(name: String) =
    (get(name) as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotBlank() }?.content?.trim()
