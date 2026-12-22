package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.containers.RestartResult

/**
 * A restart the user has asked for.
 *
 * @param startedAt when the container had last started before it
 * @param result what came of it, or null until there is an answer
 */
data class Restart(val startedAt: Instant?, val result: RestartResult?)

/**
 * The restarts the user has asked for. They run in [scope], so that one goes on while its container isn't on the
 * screen, and what came of it is still there afterwards.
 */
@Stable
class Restarts(private val scope: CoroutineScope, private val restart: suspend (Container) -> RestartResult) {
    private val latest = mutableStateMapOf<Any, Restart>()

    /**
     * The last restart of [container]. Its result is there until the host reports that the container has started again,
     * as until then the rest of what is known of it is from before.
     */
    operator fun get(container: Container): Restart? =
        latest[container.key]?.takeIf { it.result == null || it.startedAt == container.startedAt }

    fun start(container: Container) {
        val asked = Restart(container.startedAt, result = null)
        latest[container.key] = asked
        scope.launch { latest[container.key] = asked.copy(result = restart(container)) }
    }

    private val Container.key
        get() = Triple(environment, host, name)
}

/** Lasts for as long as this is part of the composition. */
@Composable
internal fun rememberRestarts(client: DeviClient): Restarts {
    val scope = rememberCoroutineScope()
    return remember(client, scope) { Restarts(scope, client::restart) }
}
