package org.vorkinn.devi.github

import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpInterceptor
import com.apollographql.apollo.network.http.HttpInterceptorChain

/** Whom requests to GitHub are from. */
fun interface GitHubAuth {
    /**
     * The token to send with a request, or null to send none. Throws only
     * [com.apollographql.apollo.exception.ApolloException]s, like the request that needs it.
     */
    suspend fun token(): String?
}

/**
 * Signs in as the GitHub App in GITHUB_APP_CLIENT_ID and GITHUB_APP_PRIVATE_KEY_BASE64. Without them, as when running
 * locally, it uses the personal token in GITHUB_TOKEN.
 */
fun gitHubAuth(env: Map<String, String>): GitHubAuth {
    val token = env["GITHUB_TOKEN"]?.takeIf { it.isNotBlank() }
    val clientId = env["GITHUB_APP_CLIENT_ID"] ?: return GitHubAuth { token }
    val privateKey = requireNotNull(env["GITHUB_APP_PRIVATE_KEY_BASE64"]) { "GITHUB_APP_PRIVATE_KEY_BASE64 isn't set" }
    return GitHubAppAuth(clientId, privateKey)
}

internal class GitHubAuthInterceptor(private val auth: GitHubAuth) : HttpInterceptor {
    override suspend fun intercept(request: HttpRequest, chain: HttpInterceptorChain): HttpResponse {
        val token = auth.token() ?: return chain.proceed(request)
        return chain.proceed(request.newBuilder().addHeader("Authorization", "Bearer $token").build())
    }
}
