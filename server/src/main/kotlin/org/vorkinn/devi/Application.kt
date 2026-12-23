package org.vorkinn.devi

import com.auth0.jwk.JwkProviderBuilder
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.localPort
import io.ktor.server.routing.routing
import java.net.URI
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.rpc.krpc.ktor.server.Krpc
import kotlinx.rpc.krpc.ktor.server.rpc
import kotlinx.rpc.krpc.serialization.json.json
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.ContainerRestarter
import org.vorkinn.devi.containers.ContainerService
import org.vorkinn.devi.containers.ContainerServiceImpl
import org.vorkinn.devi.containers.RestartHost
import org.vorkinn.devi.containers.restartHosts
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceBroker
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.DeviceService
import org.vorkinn.devi.devices.DeviceServiceImpl
import org.vorkinn.devi.devices.DeviceStatusStore
import org.vorkinn.devi.devices.TabletSsh
import org.vorkinn.devi.devices.Tablets
import org.vorkinn.devi.devices.deviceBrokers
import org.vorkinn.devi.github.GitHubClient
import org.vorkinn.devi.github.GitHubRestClient
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.GitHubServiceImpl
import org.vorkinn.devi.github.PullRequestStore
import org.vorkinn.devi.github.gitHubApolloClient
import org.vorkinn.devi.github.gitHubAuth
import org.vorkinn.devi.github.gitHubWebhook
import org.vorkinn.devi.hosts.HostService
import org.vorkinn.devi.hosts.HostServiceImpl
import org.vorkinn.devi.hosts.TailscaleClient
import org.vorkinn.devi.hosts.tailscaleClient
import org.vorkinn.devi.notifications.AnswerBroker
import org.vorkinn.devi.notifications.AnswerPublisher
import org.vorkinn.devi.notifications.ContainerWatcher
import org.vorkinn.devi.notifications.FcmSender
import org.vorkinn.devi.notifications.Installations
import org.vorkinn.devi.notifications.NotificationCentre
import org.vorkinn.devi.notifications.NotificationService
import org.vorkinn.devi.notifications.NotificationServiceImpl
import org.vorkinn.devi.notifications.RateLimit
import org.vorkinn.devi.notifications.Subject
import org.vorkinn.devi.notifications.answerBroker
import org.vorkinn.devi.notifications.notify
import org.vorkinn.devi.releases.ReleaseClient
import org.vorkinn.devi.releases.ReleaseService
import org.vorkinn.devi.releases.ReleaseServiceImpl
import org.vorkinn.devi.releases.ReleaseStore

private const val PORT = 8080

/**
 * Where other apps send notifications, without a token. Only containers on the host may reach it, so unlike [PORT] it
 * isn't one which Traefik serves.
 */
private const val NOTIFY_PORT = 8081

/** Notifications a minute. */
private const val MAX_PER_SENDER = 30

fun main() {
    // Both clients share it, so that they sign in only once.
    val auth = gitHubAuth(System.getenv())
    val apolloClient = gitHubApolloClient(auth)
    embeddedServer(
            Netty,
            configure = {
                connector { port = PORT }
                connector { port = NOTIFY_PORT }
            },
        ) {
            module(GitHubClient(apolloClient), ReleaseClient(apolloClient, GitHubRestClient(auth)))
        }
        .start(wait = true)
}

fun Application.module(
    gitHubClient: GitHubClient,
    releaseClient: ReleaseClient,
    refreshInterval: Duration = 15.minutes,
    oidcIssuer: String = requireNotNull(System.getenv("OIDC_ISSUER")) { "OIDC_ISSUER isn't set" },
    oidcClientId: String = requireNotNull(System.getenv("OIDC_CLIENT_ID")) { "OIDC_CLIENT_ID isn't set" },
    webhookSecret: String? = System.getenv("GITHUB_WEBHOOK_SECRET")?.takeIf { it.isNotBlank() },
    coalesceDelay: Duration = 1.seconds,
    installationsFile: Path? = System.getenv("INSTALLATIONS_FILE")?.takeIf { it.isNotBlank() }?.let(Path::of),
    notificationsFile: Path? = System.getenv("NOTIFICATIONS_FILE")?.takeIf { it.isNotBlank() }?.let(Path::of),
    notifyPort: Int = NOTIFY_PORT,
    fcmServiceAccount: String? = System.getenv("FCM_SERVICE_ACCOUNT_BASE64")?.takeIf { it.isNotBlank() },
    deviceBrokers: Map<DeviceEnvironment, DeviceBroker> = deviceBrokers(System.getenv()),
    restartHosts: Map<DeviceEnvironment, RestartHost> = restartHosts(System.getenv()),
    answerBroker: AnswerBroker? = answerBroker(System.getenv()),
    tailscale: TailscaleClient? = tailscaleClient(System.getenv()),
) {
    configureAuth(oidcIssuer, oidcClientId)
    val installations = Installations(installationsFile)
    // Without a key, as when running locally, nothing is sent.
    val sender = fcmServiceAccount?.let { FcmSender(it, installations) }
    val centre = notificationCentre(notificationsFile, sender, answerBroker)
    val store =
        PullRequestStore(
            gitHubClient,
            refreshInterval,
            coalesceDelay,
            notify = centre::send,
            alerted = {
                centre.notifications.value.mapNotNull { (it.notification.subject as? Subject.PullRequest)?.url }
            },
            // Nothing is left to do about one which is merged or closed.
            closed = { pr -> centre.clear { it is Subject.PullRequest && pr.isAt(it.url) } },
        )
    val releases = ReleaseStore(releaseClient, refreshInterval, coalesceDelay)
    val devices = MutableStateFlow<List<Device>>(emptyList())
    val containers = MutableStateFlow<List<Container>>(emptyList())
    val deviceStores = deviceBrokers.map { (environment, broker) ->
        DeviceStatusStore(environment, broker, devices, containers, ContainerWatcher(centre::send))
    }
    val restarters = restartHosts.mapValues { (_, host) -> ContainerRestarter(host)::restart }
    val tablets = tailscale?.let {
        val ssh = TabletSsh()
        Tablets(it::hosts, ssh::screenshot, ssh::checkForUpdate)
    }

    install(Krpc)
    launch { store.run() }
    launch { releases.run() }
    deviceStores.forEach { launch { it.run() } }
    launch { centre.run() }
    sender?.let { launch { it.run() } }
    tailscale?.let { client -> monitor.subscribe(ApplicationStopped) { client.close() } }
    routing {
        authenticate("pocket-id") {
            rpc("/rpc") {
                rpcConfig {
                    serialization { json() }
                }
                registerService<GitHubService> { GitHubServiceImpl(store.pullRequests, gitHubClient) }
                registerService<ReleaseService> {
                    ReleaseServiceImpl(releases.projects, releases.jobs, releaseClient, releases::refresh)
                }
                registerService<DeviceService> {
                    DeviceServiceImpl(devices, tablets?.let { it::screenshot }, tablets?.let { it::checkForUpdate })
                }
                registerService<ContainerService> { ContainerServiceImpl(containers, restarters) }
                registerService<HostService> { HostServiceImpl { tailscale?.hosts().orEmpty() } }
                registerService<NotificationService> { NotificationServiceImpl(installations, centre) }
            }
        }
        // Signed by GitHub rather than sent with a token. Without a secret, as when running locally, there is no route.
        webhookSecret?.let { secret ->
            gitHubWebhook(secret, store::refresh) { (repo, workflow) ->
                if (workflow == null) releases.refresh(repo) else releases.runChanged(repo, workflow)
            }
        }
        // By the port the connection came in on, whatever its headers say.
        localPort(notifyPort) { notify(RateLimit(MAX_PER_SENDER, 1.minutes), centre::add, centre::cancel) }
    }
}

/** The centre, which tells the phones through [sender] and whoever asked through [answerBroker], where there is one. */
private fun Application.notificationCentre(
    file: Path?,
    sender: FcmSender?,
    answerBroker: AnswerBroker?,
): NotificationCentre {
    // Without a broker, as when running locally, the answers stay in the app.
    val answers = answerBroker?.let(::AnswerPublisher)
    answers?.let { launch { it.run() } }
    return NotificationCentre(
        file,
        answered = { answers?.publish(it) },
        dismiss = { sender?.dismiss(it) },
        push = { sender?.send(it) },
    )
}

fun Application.configureAuth(issuer: String, clientId: String) {
    val jwks = JwkProviderBuilder(URI("$issuer/.well-known/jwks.json").toURL()).cached(10, 24, TimeUnit.HOURS).build()

    install(Authentication) {
        jwt("pocket-id") {
            verifier(jwks, issuer) {
                withAudience(clientId)
            }
            validate { JWTPrincipal(it.payload) }
        }
    }
}
