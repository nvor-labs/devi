package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay

private val TICK = 10.seconds

/** The time by [clock], which moves on by itself every 10 seconds while the screen is showing. */
@Composable
internal fun rememberNow(clock: Clock): State<Instant> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(clock.now(), clock, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = clock.now()
                delay(TICK)
            }
        }
    }
}
