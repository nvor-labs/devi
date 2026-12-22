package org.vorkinn.devi

import com.apollographql.mockserver.MockRequest
import com.apollographql.mockserver.MockRequestBase
import com.apollographql.mockserver.MockResponse
import com.apollographql.mockserver.MockServer
import com.apollographql.mockserver.MockServerHandler
import com.apollographql.mockserver.awaitRequest
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.testing.testApplication
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.rpc.krpc.ktor.client.installKrpc
import kotlinx.rpc.krpc.ktor.client.rpc
import kotlinx.rpc.krpc.serialization.json.json
import kotlinx.rpc.withService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.vorkinn.devi.containers.CADDY
import org.vorkinn.devi.containers.ContainerService
import org.vorkinn.devi.containers.container
import org.vorkinn.devi.containers.containerJson
import org.vorkinn.devi.devices.DeviceBroker
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.DeviceService
import org.vorkinn.devi.devices.KITCHEN
import org.vorkinn.devi.devices.TestMosquitto
import org.vorkinn.devi.devices.device
import org.vorkinn.devi.devices.deviceJson
import org.vorkinn.devi.github.GitHubClient
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.MergeResult
import org.vorkinn.devi.github.PullRequestCheck
import org.vorkinn.devi.github.PullRequestCheckStatus
import org.vorkinn.devi.github.SECRET
import org.vorkinn.devi.github.checkRunJson
import org.vorkinn.devi.github.enqueueJson
import org.vorkinn.devi.github.enqueueMergeTarget
import org.vorkinn.devi.github.enqueueMutationSuccess
import org.vorkinn.devi.github.enqueueNode
import org.vorkinn.devi.github.enqueuePullRequest
import org.vorkinn.devi.github.enqueueSearchResult
import org.vorkinn.devi.github.gitHubApolloClient
import org.vorkinn.devi.github.pullRequestDetailJson
import org.vorkinn.devi.github.pullRequestJson
import org.vorkinn.devi.github.sign
import org.vorkinn.devi.hosts.HostService
import org.vorkinn.devi.hosts.TailscaleClient
import org.vorkinn.devi.hosts.host
import org.vorkinn.devi.hosts.tailscaleDeviceJson
import org.vorkinn.devi.notifications.AnswerBroker
import org.vorkinn.devi.notifications.AnswerResult
import org.vorkinn.devi.notifications.Installations
import org.vorkinn.devi.notifications.Notification
import org.vorkinn.devi.notifications.NotificationService
import org.vorkinn.devi.notifications.Subject
import org.vorkinn.devi.notifications.TestAnswerBroker
import org.vorkinn.devi.releases.FakeGitHub
import org.vorkinn.devi.releases.ReleaseService
import org.vorkinn.devi.releases.SERVER_REPO
import org.vorkinn.devi.releases.StartResult
import org.vorkinn.devi.releases.repositoryJson
import org.vorkinn.devi.releases.runJson
import org.vorkinn.devi.releases.unreachableReleases

class ApplicationTest {

    private val serverError = MockResponse.Builder().statusCode(500).build()

    private val opened = mutableListOf<AutoCloseable>()

    @AfterTest fun closeServers() = opened.forEach { it.close() }

    private fun mockServer() = MockServer().also { opened += it }

    @Test
    fun `open pull requests keep reaching clients over RPC when a fetch fails`() = testApplication {
        val gitHub = mockServer()
        gitHub.enqueue(serverError)
        gitHub.enqueueSearchResult(pullRequestJson(number = 1))
        val apolloClient = gitHubApolloClient("test-token", gitHub.url())
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(apolloClient),
                unreachableReleases(),
                refreshInterval = 50.milliseconds,
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
                coalesceDelay = 10.milliseconds,
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }

        val received =
            withTimeout(10.seconds) {
                rpcClient
                    .withService<GitHubService>()
                    .pullRequests()
                    .map { prs -> prs.map { it.number } }
                    // Clients see an empty list until the first fetch that succeeds.
                    .dropWhile { it.isEmpty() }
                    .onEach {
                        if (it == listOf(1)) {
                            gitHub.enqueue(serverError)
                            gitHub.enqueueSearchResult(pullRequestJson(number = 2))
                        }
                    }
                    .take(2)
                    .toList()
            }

        assertEquals(listOf(listOf(1), listOf(2)), received)
    }

    @Test
    fun `a signed webhook delivery reaches clients over RPC without a token`() = testApplication {
        val gitHub = mockServer()
        gitHub.enqueueSearchResult(pullRequestJson(number = 1))
        val apolloClient = gitHubApolloClient("test-token", gitHub.url())
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(apolloClient),
                unreachableReleases(),
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
                webhookSecret = SECRET,
                coalesceDelay = 10.milliseconds,
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }
        val delivery =
            """
            { "pull_request": { "number": 1 }, "repository": { "name": "devi", "owner": { "login": "nvor-labs" } } }
        """

        val received =
            withTimeout(10.seconds) {
                rpcClient
                    .withService<GitHubService>()
                    .pullRequests()
                    .map { prs -> prs.map { it.title } }
                    .dropWhile { it.isEmpty() }
                    .onEach {
                        if (it == listOf("Add webhooks")) {
                            gitHub.enqueuePullRequest(pullRequestJson(number = 1, title = "Renamed"))
                            val response =
                                client.post("/webhooks/github") {
                                    header("X-Hub-Signature-256", sign(delivery))
                                    setBody(delivery)
                                }
                            assertEquals(HttpStatusCode.Accepted, response.status)
                        }
                    }
                    .take(2)
                    .toList()
            }

        assertEquals(listOf(listOf("Add webhooks"), listOf("Renamed")), received)
    }

    @Test
    fun `a pull request's detail reaches clients over RPC`() = testApplication {
        val gitHub = mockServer()
        gitHub.enqueueSearchResult(pullRequestJson(number = 1))
        val apolloClient = gitHubApolloClient("test-token", gitHub.url())
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(apolloClient),
                unreachableReleases(),
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
            )
        }
        val service = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }
            .withService<GitHubService>()

        val detail =
            withTimeout(10.seconds) {
                // The server's own first fetch takes the first answer, so wait for it before queueing another.
                service.pullRequests().first { it.isNotEmpty() }
                gitHub.enqueueNode(pullRequestDetailJson(number = 1, checks = listOf(checkRunJson("server"))))
                service.pullRequestDetail("PR_1")
            }

        assertEquals("PR_1", detail.pullRequest.id)
        assertEquals("Adds webhooks.", detail.body)
        assertEquals(listOf(PullRequestCheck("server", PullRequestCheckStatus.SUCCESS, null)), detail.checks)
    }

    @Test
    fun `an environment which can't be reached holds up neither the other one nor pull requests`() = testApplication {
        TestMosquitto.reset()
        TestMosquitto.write(KITCHEN, deviceJson())
        TestMosquitto.writeContainer(CADDY, containerJson())
        val gitHub = mockServer()
        gitHub.enqueueSearchResult(pullRequestJson(number = 1))
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(gitHubApolloClient("test-token", gitHub.url())),
                unreachableReleases(),
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
                deviceBrokers =
                    mapOf(
                        DeviceEnvironment.PRODUCTION to DeviceBroker("127.0.0.1", 1, "test-password"),
                        DeviceEnvironment.DEV to TestMosquitto.broker(),
                    ),
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }

        val (devices, containers) =
            withTimeout(10.seconds) {
                rpcClient.withService<GitHubService>().pullRequests().first { it.isNotEmpty() }
                rpcClient.withService<DeviceService>().devices().first { it.isNotEmpty() } to
                    rpcClient.withService<ContainerService>().containers().first { it.isNotEmpty() }
            }

        assertEquals(listOf(device()), devices)
        assertEquals(listOf(container()), containers)
    }

    @Test
    fun `the tailnet's hosts reach clients over RPC`() = testApplication {
        val tailscale = mockServer()
        tailscale.enqueueJson("""{ "access_token": "test-token", "expires_in": 3600 }""")
        tailscale.enqueueJson("""{ "devices": [${tailscaleDeviceJson("nikolai-server")}] }""")
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(gitHubApolloClient("test-token", "http://127.0.0.1:1")),
                unreachableReleases(),
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
                tailscale = TailscaleClient("test-id", "test-secret", tailscale.url().removeSuffix("/")),
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }

        val hosts = withTimeout(10.seconds) { rpcClient.withService<HostService>().hosts().first() }

        assertEquals(listOf(host("nikolai-server")), hosts)
    }

    @Test
    fun `an installation registered over RPC is kept`() = testApplication {
        val identityProvider = TestIdentityProvider()
        val file = createTempDirectory().resolve("installations.json")
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(gitHubApolloClient("test-token", "http://127.0.0.1:1")),
                unreachableReleases(),
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
                installationsFile = file,
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }

        withTimeout(10.seconds) { rpcClient.withService<NotificationService>().register("phone") }

        assertEquals(setOf("phone"), Installations(file).all())
    }

    /** Serves on a main port and one for senders, which it returns, over real connections. */
    private fun serveOnTwoPorts(identityProvider: TestIdentityProvider, answerBroker: AnswerBroker? = null): List<Int> {
        val (mainPort, senderPort) = List(2) { ServerSocket(0) }.onEach { it.close() }.map { it.localPort }
        val server =
            embeddedServer(
                    Netty,
                    configure = {
                        listOf(mainPort, senderPort).forEach {
                            connector {
                                host = "127.0.0.1"
                                port = it
                            }
                        }
                    },
                ) {
                    module(
                        GitHubClient(gitHubApolloClient("test-token", "http://127.0.0.1:1")),
                        unreachableReleases(),
                        oidcIssuer = identityProvider.issuer,
                        oidcClientId = CLIENT_ID,
                        notifyPort = senderPort,
                        fcmServiceAccount = null,
                        answerBroker = answerBroker,
                    )
                }
                .start()
        opened += AutoCloseable { server.stop(0, 0) }
        return listOf(mainPort, senderPort)
    }

    @Test
    fun `a question a sender posts is answered over RPC, once, and the answer waits on the broker`() {
        val identityProvider = TestIdentityProvider().also { opened += it }
        val (mainPort, senderPort) = serveOnTwoPorts(identityProvider, TestAnswerBroker.broker())
        val client = HttpClient(CIO) { installKrpc { serialization { json() } } }.also { opened += it }

        runBlocking {
            val response =
                client.post("http://127.0.0.1:$senderPort/notify/ci") {
                    header("Choices", "Approve, Deny")
                    setBody("Deploy?")
                }
            val id = Json.parseToJsonElement(response.bodyAsText()).jsonObject.getValue("id").jsonPrimitive.content
            val rpcClient = client.rpc("ws://127.0.0.1:$mainPort/rpc") { bearerAuth(identityProvider.token()) }
            val notifications = rpcClient.withService<NotificationService>()

            assertEquals(AnswerResult.GONE, notifications.answer(id, "Later"))
            assertEquals(AnswerResult.TAKEN, notifications.answer(id, "Deny"))
            assertEquals(AnswerResult.ANSWERED_BEFORE, notifications.answer(id, "Approve"))

            val kept = withTimeout(10.seconds) { notifications.notifications().first() }.single()
            assertEquals(listOf("Approve", "Deny"), kept.notification.choices)
            assertEquals("Deny", kept.answer?.choice)
            val published = assertNotNull(TestAnswerBroker.retained("devi/notifications/$id/response"))
            val payload = Json.parseToJsonElement(published.payloadAsBytes.decodeToString()).jsonObject
            assertEquals(listOf(id, "Deny"), listOf("id", "choice").map { payload.getValue(it).jsonPrimitive.content })
            assertEquals("${kept.answer?.answeredAt}", payload.getValue("answeredAt").jsonPrimitive.content)
        }
    }

    /** Over real connections, as the test client has no ports. */
    @Test
    fun `what a sender posts reaches clients over RPC, and is only taken on a port of its own`() {
        val identityProvider = TestIdentityProvider().also { opened += it }
        val (mainPort, senderPort) = serveOnTwoPorts(identityProvider)
        val client = HttpClient(CIO) { installKrpc { serialization { json() } } }.also { opened += it }

        runBlocking {
            val responses =
                listOf(mainPort, senderPort).map { port ->
                    client.post("http://127.0.0.1:$port/notify/backup") {
                        // What the connection came in on counts, not what it says.
                        header("X-Forwarded-Port", "$senderPort")
                        setBody("Disk full")
                    }
                }
            val rpcClient = client.rpc("ws://127.0.0.1:$mainPort/rpc") { bearerAuth(identityProvider.token()) }
            val notifications = rpcClient.withService<NotificationService>()
            val received = withTimeout(10.seconds) { notifications.notifications().first() }

            assertEquals(listOf(HttpStatusCode.NotFound, HttpStatusCode.OK), responses.map { it.status })
            assertEquals(
                listOf(Notification("backup", "Disk full", Subject.Sender("backup", null))),
                received.map { it.notification },
            )

            // The sender takes it back by the ID it was answered with, on its own port only.
            val id = Json.parseToJsonElement(responses.last().bodyAsText()).jsonObject.getValue("id").jsonPrimitive
            assertEquals(received.single().id, id.content)
            val cancelled =
                listOf(mainPort, senderPort).map { port ->
                    client.delete("http://127.0.0.1:$port/notify/backup/${id.content}").status
                }
            assertEquals(listOf(HttpStatusCode.NotFound, HttpStatusCode.OK), cancelled)
            withTimeout(10.seconds) { notifications.notifications().first { it.isEmpty() } }
        }
    }

    @Test
    fun `a pull request's notification reaches clients over RPC, without a key for FCM`() = testApplication {
        val gitHub = mockServer()
        gitHub.enqueueSearchResult(pullRequestJson(number = 1))
        gitHub.enqueueSearchResult(pullRequestJson(number = 1, mergeable = "CONFLICTING"))
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(gitHubApolloClient("test-token", gitHub.url())),
                unreachableReleases(),
                refreshInterval = 50.milliseconds,
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
                fcmServiceAccount = null,
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }

        val received =
            withTimeout(10.seconds) {
                rpcClient.withService<NotificationService>().notifications().first { it.isNotEmpty() }
            }

        assertEquals(listOf("Merge conflict"), received.map { it.notification.title })
    }

    @Test
    fun `a merged pull request's notifications leave the list`() = testApplication {
        // The pull request as GitHub has it now, which it answers every question from.
        val pullRequest = AtomicReference(pullRequestJson(number = 1))
        val handler =
            object : MockServerHandler {
                override fun handle(request: MockRequestBase): MockResponse {
                    val now = pullRequest.get()
                    val open = if ("\"OPEN\"" in now) now else ""
                    val search = "GetOpenPullRequests" in (request as MockRequest).body.utf8()
                    val data =
                        if (search) """{ "search": { "nodes": [$open] } }"""
                        else """{ "repository": { "pullRequest": $now } }"""
                    return MockResponse.Builder()
                        .addHeader("Content-Type", "application/json")
                        .body("""{ "data": $data }""")
                        .build()
                }
            }
        val gitHub = MockServer.Builder().handler(handler).build().also { opened += it }
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(gitHubApolloClient("test-token", gitHub.url())),
                unreachableReleases(),
                refreshInterval = 50.milliseconds,
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
                coalesceDelay = 10.milliseconds,
                fcmServiceAccount = null,
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }
        val notifications = rpcClient.withService<NotificationService>()

        // The first list only says what there is.
        withTimeout(10.seconds) { rpcClient.withService<GitHubService>().pullRequests().first { it.isNotEmpty() } }
        pullRequest.set(pullRequestJson(number = 1, mergeable = "CONFLICTING"))
        val told = withTimeout(10.seconds) { notifications.notifications().first { it.isNotEmpty() } }
        pullRequest.set(pullRequestJson(number = 1, state = "MERGED"))
        val left = withTimeout(10.seconds) { notifications.notifications().first { it.isEmpty() } }

        assertEquals(listOf("Merge conflict"), told.map { it.notification.title })
        assertEquals(emptyList(), left)
    }

    @Test
    fun `a merge asked for over RPC is carried out`() = testApplication {
        val gitHub = mockServer()
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(gitHubApolloClient("test-token", gitHub.url())),
                unreachableReleases(),
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
            )
        }
        val rpcClient = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }
        val service = rpcClient.withService<GitHubService>()

        val results =
            withTimeout(10.seconds) {
                // The first fetch of the list, before which the merge's answers can't be queued.
                gitHub.enqueueSearchResult("")
                startApplication()
                gitHub.awaitRequest()
                gitHub.enqueueMergeTarget(pullRequestJson(number = 1))
                gitHub.enqueueMutationSuccess("mergePullRequest")
                val merged = service.merge("PR_1", "0123456789abcdef0123456789abcdef01234567")
                gitHub.enqueueMergeTarget(pullRequestJson(number = 1, autoMergeEnabled = true))
                listOf(merged, service.merge("PR_1", "0123456789abcdef0123456789abcdef01234567"))
            }

        assertEquals(listOf(MergeResult.Merged, MergeResult.Refused("Merges when green")), results)
    }

    @Test
    fun `a release asked for over RPC is made, and a webhook delivery shows its run`() = testApplication {
        val gitHub = FakeGitHub().also { opened += it }
        gitHub.repositories[SERVER_REPO] = repositoryJson(tags = mapOf("v1.1.0" to "older"))
        val releaseClient = gitHub.client()
        val identityProvider = TestIdentityProvider()
        application {
            monitor.subscribe(ApplicationStopped) { identityProvider.close() }
            module(
                GitHubClient(gitHubApolloClient("test-token", "http://127.0.0.1:1")),
                releaseClient,
                oidcIssuer = identityProvider.issuer,
                oidcClientId = CLIENT_ID,
                webhookSecret = SECRET,
                coalesceDelay = 10.milliseconds,
            )
        }
        val service = createClient {
            installKrpc { serialization { json() } }
        }
            .rpc("/rpc") { bearerAuth(identityProvider.token()) }
            .withService<ReleaseService>()
        val delivery =
            """
            {
              "workflow_run": { "path": ".github/workflows/release.yml" },
              "repository": { "name": "countdown-server", "full_name": "$SERVER_REPO", "owner": { "login": "nvor-labs" } }
            }
        """

        val runs =
            withTimeout(10.seconds) {
                assertEquals(listOf(SERVER_REPO), service.projects().first().map { it.repo })
                assertEquals(StartResult.Started, service.release(SERVER_REPO, "v1.2.0", commit = "head"))

                gitHub.runs(SERVER_REPO, "release.yml", runJson(1, "v1.2.0", branch = "v1.2.0", conclusion = null))
                client.post("/webhooks/github") {
                    header("X-Hub-Signature-256", sign(delivery))
                    setBody(delivery)
                }
                service.projects().map { it.single().runs }.first { it.isNotEmpty() }
            }

        assertEquals(listOf("v1.2.0"), runs.map { it.title })
        assertEquals(1, gitHub.writes.size)
    }
}
