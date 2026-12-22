package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The phone's pictures. */
internal fun interface Gallery {
    /** Adds a picture of [title] as it is, and returns whether that worked. */
    suspend fun save(png: ByteArray, title: String, takenAt: Instant): Boolean
}

/** Null on a phone on which the app can't add pictures. */
@Composable internal expect fun rememberGallery(): Gallery?

/**
 * Saves a picture once.
 *
 * @param save returns whether it worked
 */
internal class Saving(private val scope: CoroutineScope, private val save: suspend () -> Boolean) {
    enum class State {
        NOT_SAVED,
        SAVING,
        SAVED,
        FAILED,
    }

    var state by mutableStateOf(State.NOT_SAVED)
        private set

    fun start() {
        state = State.SAVING
        scope.launch { state = if (save()) State.SAVED else State.FAILED }
    }
}
