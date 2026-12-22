package org.vorkinn.devi

import com.apollographql.apollo.exception.ApolloException
import com.auth0.jwk.JwkProviderBuilder
import io.ktor.server.application.*
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.routing.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.rpc.krpc.ktor.server.Krpc
import kotlinx.rpc.krpc.ktor.server.rpc
import kotlinx.rpc.krpc.serialization.json.json
import org.vorkinn.devi.github.GitHubClient
import org.vorkinn.devi.github.GitHubService
import org.vorkinn.devi.github.GitHubServiceImpl
import org.vorkinn.devi.github.PullRequest
import org.vorkinn.devi.github.gitHubApolloClient
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes


fun main() {
    embeddedServer(Netty, port = 8080, host = "0.0.0.0", module = Application::module)
        .start(wait = true)
}

fun Application.module(
    gitHubClient: GitHubClient = GitHubClient(gitHubApolloClient(System.getenv())),
    refreshInterval: Duration = 15.minutes,
    oidcIssuer: String = requireNotNull(System.getenv("OIDC_ISSUER")) { "OIDC_ISSUER isn't set" },
    oidcClientId: String = requireNotNull(System.getenv("OIDC_CLIENT_ID")) { "OIDC_CLIENT_ID isn't set" },
) {
    configureAuth(oidcIssuer, oidcClientId)
    val prs = MutableStateFlow<List<PullRequest>>(emptyList())

    install(Krpc)
    launch {
        while (isActive) {
            try {
                prs.value = gitHubClient.getOpenPullRequests()
            } catch (e: ApolloException) {
                log.error("Couldn't fetch the open pull requests, keeping the last list", e)
            }
            delay(refreshInterval)
        }
    }
    routing {
        authenticate("pocket-id") {
            rpc("/rpc") {
                rpcConfig {
                    serialization { json() }
                }
                registerService<GitHubService> { GitHubServiceImpl(prs) }
            }
        }
    }
}

fun Application.configureAuth(issuer: String, clientId: String) {
    val jwks = JwkProviderBuilder(URI("$issuer/.well-known/jwks.json").toURL())
        .cached(10, 24, TimeUnit.HOURS)
        .build()

    install(Authentication) {
        jwt("pocket-id") {
            verifier(jwks, issuer) {
                withAudience(clientId)
            }
            validate { JWTPrincipal(it.payload) }
        }
    }
}
