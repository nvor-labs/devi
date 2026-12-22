@file:Suppress("MatchingDeclarationName") // Named after the route, not the Change it reports.

package org.vorkinn.devi.github

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.header
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.utils.io.readRemaining
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Something on GitHub that has to be fetched again. */
sealed interface Change {
    /** The whole list of open pull requests. */
    data object All : Change

    data class One(val owner: String, val repo: String, val number: Int) : Change
}

/** GitHub sends nothing larger. */
private const val MAX_PAYLOAD_BYTES = 25 * 1024 * 1024

/**
 * Takes the GitHub App's webhook deliveries at /webhooks/github. They need no token, but must be signed with the
 * webhook's [secret].
 */
fun Route.gitHubWebhook(secret: String, onChange: (Change) -> Unit) {
    val key = SecretKeySpec(secret.toByteArray(), "HmacSHA256")

    post("/webhooks/github") {
        val body = call.receiveChannel().readRemaining(MAX_PAYLOAD_BYTES + 1L).readByteArray()
        if (body.size > MAX_PAYLOAD_BYTES) return@post call.respond(HttpStatusCode.PayloadTooLarge)
        if (!isSigned(body, call.request.header("X-Hub-Signature-256"), key)) {
            return@post call.respond(HttpStatusCode.Unauthorized)
        }
        val payload =
            try {
                Json.parseToJsonElement(body.decodeToString()) as? JsonObject
            } catch (ignored: SerializationException) {
                null
            } ?: return@post call.respond(HttpStatusCode.BadRequest)

        changes(payload).forEach(onChange)
        call.respond(HttpStatusCode.Accepted)
    }
}

private fun isSigned(body: ByteArray, signature: String?, key: SecretKeySpec): Boolean {
    if (signature == null) return false
    val mac = Mac.getInstance(key.algorithm).apply { init(key) }
    val expected = "sha256=" + mac.doFinal(body).toHexString()
    // Takes the same time wherever the two differ.
    return MessageDigest.isEqual(expected.toByteArray(), signature.toByteArray())
}

/**
 * What the event in [payload] changed: the pull requests it names, or the whole list if it names none, as a push or a
 * commit status does.
 */
@Suppress("ReturnCount") // Each early return is one kind of event.
private fun changes(payload: JsonObject): List<Change> {
    val repository = payload.obj("repository") ?: return listOf(Change.All)
    val owner = repository.obj("owner")?.string("login") ?: return listOf(Change.All)
    val repo = repository.string("name") ?: return listOf(Change.All)
    // The list only has the organization's pull requests.
    if (!owner.equals("nvor-labs", ignoreCase = true)) return emptyList()

    fun one(pullRequest: JsonObject?) = pullRequest?.int("number")?.let { Change.One(owner, repo, it) }

    one(payload.obj("pull_request"))?.let {
        return listOf(it)
    }
    // Comments on pull requests arrive as comments on issues.
    payload.obj("issue")?.let { issue ->
        return listOfNotNull(one(issue).takeIf { "pull_request" in issue })
    }

    val check = payload.obj("check_run") ?: payload.obj("check_suite")
    val checked = (check?.get("pull_requests") as? JsonArray).orEmpty().mapNotNull { one(it as? JsonObject) }
    return checked.ifEmpty { listOf(Change.All) }
}

private fun JsonObject.obj(name: String) = get(name) as? JsonObject

private fun JsonObject.string(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.int(name: String) = (get(name) as? JsonPrimitive)?.intOrNull
