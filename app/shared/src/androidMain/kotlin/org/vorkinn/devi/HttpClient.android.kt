package org.vorkinn.devi

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

internal actual fun pingingHttpClient(pingInterval: Duration, configure: HttpClientConfig<*>.() -> Unit): HttpClient =
    HttpClient(OkHttp) {
        // OkHttp ignores the ping interval of Ktor's WebSockets plugin.
        engine { config { pingInterval(pingInterval.inWholeMilliseconds, TimeUnit.MILLISECONDS) } }
        configure()
    }
