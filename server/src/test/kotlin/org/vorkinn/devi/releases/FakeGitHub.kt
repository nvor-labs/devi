package org.vorkinn.devi.releases

import com.apollographql.mockserver.MockRequest
import com.apollographql.mockserver.MockRequestBase
import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.MockServerHandler
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.io.encoding.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.vorkinn.devi.github.GitHubRestClient
import org.vorkinn.devi.github.gitHubApolloClient

const val SERVER_REPO = "nvor-labs/countdown-server"

/** GitHub with the repositories and runs it's given, in whatever order it's asked for them. */
class FakeGitHub : AutoCloseable {
    /** By their owner and name. */
    val repositories = ConcurrentHashMap<String, JsonObject>()

    /** By method and path, without the query: what to answer other than what the rest here comes to. */
    val answers = ConcurrentHashMap<String, MockResponse>()

    /** The method and path of each request, with the body of those which have one. */
    val requests = CopyOnWriteArrayList<String>()

    /** By the workflow's file, such as `nvor-labs/devi/deploy.yml`, the newest first. */
    private val runs = ConcurrentHashMap<String, List<JsonObject>>()
    /** By the run's ID. */
    private val jobs = ConcurrentHashMap<String, List<JsonObject>>()
    /** The workflow files as of any commit, by the repository and the file's name. */
    private val files = ConcurrentHashMap<String, String>()
    private val waiting = ConcurrentHashMap.newKeySet<String>()

    private val server =
        MockServer.Builder()
            .handler(
                object : MockServerHandler {
                    override fun handle(request: MockRequestBase) = answer(request)
                }
            )
            .build()

    override fun close() = server.close()

    val writes
        get() = requests.filter { it.startsWith("POST") && "/graphql" !in it }

    fun runs(repo: String, file: String, vararg newestFirst: JsonObject) {
        runs["$repo/$file"] = newestFirst.toList()
    }

    fun jobs(run: Long, vararg listed: JsonObject) {
        jobs["$run"] = listed.toList()
    }

    fun file(repo: String, file: String, text: String) {
        files["$repo/$file"] = text
    }

    /** Has a run wait for someone to approve it, or no longer. */
    fun waitForApproval(run: Long, waits: Boolean = true) {
        if (waits) waiting += "$run" else waiting -= "$run"
    }

    /** @param timeout how long to wait for an answer to what isn't GraphQL */
    suspend fun client(timeout: Duration = 10.seconds): ReleaseClient {
        val url = server.url().removeSuffix("/")
        return ReleaseClient(
            gitHubApolloClient("test-token", "$url/graphql"),
            GitHubRestClient({ "test-token" }, url, timeout),
        )
    }

    private fun answer(request: MockRequestBase): MockResponse {
        val path = request.path.substringBefore('?')
        val body = (request as MockRequest).body.utf8()
        requests += "${request.method} ${request.path} $body".trim()
        answers["${request.method} $path"]?.let {
            return it
        }
        val run = Regex("/actions/runs/(\\d+)/pending_deployments").find(path)?.groupValues?.get(1)
        val file = Regex("/repos/(.+)/actions/workflows/(.+)/runs").find(path)?.destructured
        val jobsOf = Regex("/actions/runs/(\\d+)/jobs").find(path)?.groupValues?.get(1)
        val content = Regex("/repos/(.+)/contents/.github/workflows/(.+)").find(path)?.destructured
        return when {
            path == "/graphql" -> json(query(Json.parseToJsonElement(body).jsonObject))
            run != null -> json(if (run in waiting) """[{ "environment": { "name": "approve-prod" } }]""" else "[]")
            jobsOf != null -> json("""{ "jobs": ${JsonArray(jobs[jobsOf].orEmpty())} }""")
            content != null -> content(files["${content.component1()}/${content.component2()}"])
            file != null -> runs(file.component1(), file.component2(), request.path)
            request.method == "POST" -> json("{}")
            else -> refusal(404, "Not Found")
        }
    }

    private fun runs(repo: String, file: String, path: String): MockResponse {
        val all = runs["$repo/$file"] ?: return refusal(404, "Not Found")
        val some = if ("status=success" in path) all.filter { it["conclusion"] == JsonPrimitive("success") } else all
        val limit = Regex("per_page=(\\d+)").find(path)!!.groupValues[1].toInt()
        return json("""{ "total_count": ${some.size}, "workflow_runs": ${JsonArray(some.take(limit))} }""")
    }

    /** GitHub breaks it into lines. */
    private fun content(text: String?): MockResponse {
        if (text == null) return refusal(404, "Not Found")
        val content = JsonPrimitive(Base64.Mime.encode(text.encodeToByteArray()))
        return json("""{ "encoding": "base64", "content": $content }""")
    }

    private fun query(request: JsonObject): String {
        val variables = request.getValue("variables").jsonObject
        return if (request.getValue("operationName").jsonPrimitive.content == "GetProjects") {
            val nodes = JsonArray(repositories.values.toList())
            """{ "data": { "organization": { "repositories": { "nodes": $nodes } } } }"""
        } else {
            val (owner, name) = listOf("owner", "name").map { variables.getValue(it).jsonPrimitive.content }
            repositories["$owner/$name"]?.let { """{ "data": { "repository": $it } }""" }
                ?: """{ "data": { "repository": null }, "errors": [{ "type": "NOT_FOUND", "message": "No such" }] }"""
        }
    }

    private fun json(body: String) = MockResponse.Builder().body(body).build()
}

/** For a server whose releases don't matter. */
fun unreachableReleases() =
    ReleaseClient(
        gitHubApolloClient("test-token", "http://127.0.0.1:1"),
        GitHubRestClient({ "test-token" }, "http://127.0.0.1:1"),
    )

fun refusal(status: Int, message: String) =
    MockResponse.Builder().statusCode(status).body("""{ "message": "$message" }""").build()

/** A repository as GetProjects answers. [tags] are names with their commits, and each release is of a tag. */
fun repositoryJson(
    repo: String = SERVER_REPO,
    head: String? = "head",
    workflows: Map<String, String> = mapOf("release.yml" to BUMP_RELEASE, "promote.yml" to PROMOTE),
    tags: Map<String, String> = emptyMap(),
    annotatedTags: Map<String, String> = emptyMap(),
    releases: List<String> = tags.keys.toList(),
    drafts: List<String> = emptyList(),
): JsonObject {
    val files = workflows.map { (file, text) ->
        """{ "name": "$file", "object": { "__typename": "Blob", "text": ${JsonPrimitive(text)} } }"""
    }
    val commit = """{ "__typename": "Commit", "oid": "$head", "messageHeadline": "Add webhooks" }"""
    val refs =
        tags.map { (tag, oid) -> """{ "name": "$tag", "target": { "__typename": "Commit", "oid": "$oid" } }""" } +
            annotatedTags.map { (tag, oid) ->
                val target = """{ "__typename": "Commit", "oid": "$oid" }"""
                """{ "name": "$tag", "target": { "__typename": "Tag", "oid": "tag-$tag", "target": $target } }"""
            }
    val published = releases.map { releaseJson(repo, it, """"2026-01-02T03:04:05Z"""") }
    val unpublished = drafts.map { releaseJson(repo, it, "null") }
    val json =
        """
        {
          "__typename": "Repository",
          "nameWithOwner": "$repo",
          "url": "https://github.com/$repo",
          "defaultBranchRef": ${if (head == null) "null" else """{ "name": "main", "target": $commit }"""},
          "workflows": ${if (files.isEmpty()) "null" else """{ "__typename": "Tree", "entries": $files }"""},
          "tags": { "nodes": $refs },
          "releases": { "nodes": ${published + unpublished} }
        }
        """
    return Json.parseToJsonElement(json).jsonObject
}

private fun releaseJson(repo: String, tag: String, publishedAt: String) =
    """
    {
      "tagName": "$tag",
      "url": "https://github.com/$repo/releases/tag/$tag",
      "isDraft": ${publishedAt == "null"},
      "publishedAt": $publishedAt
    }
    """

/** A run as GitHub's API lists it. One without a [conclusion] hasn't finished. */
fun runJson(
    id: Long,
    title: String,
    branch: String = "main",
    event: String = if (branch == "main") "workflow_dispatch" else "push",
    conclusion: String? = "success",
    status: String = if (conclusion == null) "in_progress" else "completed",
    startedAt: String = "2026-01-02T03:04:05Z",
    finishedAt: String = "2026-01-02T03:14:05Z",
) = buildJsonObject {
    put("id", id)
    put("name", title)
    put("display_title", title)
    put("head_branch", branch)
    put("head_sha", "sha-$id")
    put("event", event)
    put("html_url", "https://github.com/$SERVER_REPO/actions/runs/$id")
    put("status", status)
    put("conclusion", conclusion)
    put("created_at", "2026-01-01T00:00:00Z")
    put("run_started_at", startedAt)
    put("updated_at", finishedAt)
}

/** A job as GitHub's API lists it. One without a [conclusion] hasn't finished. */
fun jobJson(name: String, conclusion: String? = "success", status: String = "in_progress") = buildJsonObject {
    put("name", name)
    put("html_url", "https://github.com/$SERVER_REPO/actions/runs/1/job/$name")
    put("status", if (conclusion == null) status else "completed")
    put("conclusion", conclusion)
    put("started_at", "2026-01-02T03:04:05Z")
    put("completed_at", if (conclusion == null) null else "2026-01-02T03:05:05Z")
}
