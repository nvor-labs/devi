package org.vorkinn.devi

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import kotlin.time.Duration

/**
 * The platform's HTTP client, which pings open websockets every [pingInterval] so that a connection which has silently
 * died is noticed. Each engine has its own way of being told to.
 */
internal expect fun pingingHttpClient(pingInterval: Duration, configure: HttpClientConfig<*>.() -> Unit): HttpClient
