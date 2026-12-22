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

    data class One(val owner: String, val repo: String, val number: Int) : Change {
        /** Whether [url] is this pull request's. GitHub takes names however they're capitalised. */
        fun isAt(url: String): Boolean = url.endsWith("/$owner/$repo/pull/$number", ignoreCase = true)

        companion object {
            private val URL = Regex("https://github\\.com/([^/]+)/([^/]+)/pull/(\\d+)")

            /** The pull request at [url], or null if that's something else's. */
            fun of(url: String): One? =
                URL.matchEntire(url)?.destructured?.let { (owner, repo, number) ->
                    number.toIntOrNull()?.let { One(owner, repo, it) }
                }
        }
    }
}

/**
 * A repository whose releases have to be read again.
 *
 * @param workflow the file of the workflow which a run changed of, such as `release.yml`, or its name if it was one of
 *   the run's jobs. Null if it's something else.
 */
data class ProjectChange(val repo: String, val workflow: String? = null)

/** GitHub sends nothing larger. */
private const val MAX_PAYLOAD_BYTES = 25 * 1024 * 1024

/**
 * Takes the GitHub App's webhook deliveries at /webhooks/github. They need no token, but must be signed with the
 * webhook's [secret].
 */
fun Route.gitHubWebhook(secret: String, onChange: (Change) -> Unit, onProjectChange: (ProjectChange) -> Unit) {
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
        projectChange(payload)?.let(onProjectChange)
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
 * commit status does. A release and a workflow's run or job change none.
 */
@Suppress("ReturnCount") // Each early return is one kind of event.
private fun changes(payload: JsonObject): List<Change> {
    val repository = payload.obj("repository") ?: return listOf(Change.All)
    val owner = repository.obj("owner")?.string("login") ?: return listOf(Change.All)
    val repo = repository.string("name") ?: return listOf(Change.All)
    // The list only has the organization's pull requests.
    if (!owner.equals("nvor-labs", ignoreCase = true)) return emptyList()
    // What a run says about a pull request arrives as its checks.
    if (listOf("release", "workflow_run", "workflow_job").any { it in payload }) return emptyList()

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

/** Null if the event in [payload] changed nothing about a project's releases. */
private fun projectChange(payload: JsonObject): ProjectChange? {
    val repository = payload.obj("repository")
    val repo = repository?.string("full_name").orEmpty()
    if (repository == null || !repo.startsWith("nvor-labs/", ignoreCase = true)) return null
    val ref = payload.string("ref").orEmpty()
    val run = payload.obj("workflow_run")
    val job = payload.obj("workflow_job")
    return when {
        // Its path can end in a branch, as in `.github/workflows/release.yml@refs/heads/main`.
        run != null -> ProjectChange(repo, run.string("path").orEmpty().substringBefore('@').substringAfterLast('/'))
        // A workflow without a name is called by its path.
        job != null -> ProjectChange(repo, job.string("workflow_name").orEmpty().removePrefix(".github/workflows/"))
        "release" in payload -> ProjectChange(repo)
        // There's something new to release, or a version has been taken.
        ref == "refs/heads/${repository.string("default_branch")}" || ref.startsWith("refs/tags/") ->
            ProjectChange(repo)
        else -> null
    }
}

private fun JsonObject.obj(name: String) = get(name) as? JsonObject

private fun JsonObject.string(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.int(name: String) = (get(name) as? JsonPrimitive)?.intOrNull
