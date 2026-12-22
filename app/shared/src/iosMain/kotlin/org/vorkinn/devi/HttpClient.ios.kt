package org.vorkinn.devi

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.websocket.WebSockets
import kotlin.time.Duration

internal actual fun pingingHttpClient(pingInterval: Duration, configure: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(Darwin) {
        // Ktor's own pinger runs on top of Darwin's websockets and fails the session when no pong arrives.
        install(WebSockets) { pingIntervalMillis = pingInterval.inWholeMilliseconds }
        configure()
    }
