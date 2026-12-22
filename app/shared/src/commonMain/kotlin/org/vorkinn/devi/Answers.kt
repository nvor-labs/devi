package org.vorkinn.devi

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.vorkinn.devi.notifications.AnswerResult

/**
 * An answer the user has given to a notification.
 *
 * @param failure why the server didn't take it, or null while it's on its way and once it has
 */
data class Answering(val choice: String, val failure: String?)

/**
 * The answers the user has given. They are sent in [scope], so that one goes on while the alerts aren't on the screen.
 * Once the server has one, the list of alerts says so itself.
 *
 * @param answer null if the server didn't answer
 */
@Stable
class Answers(
    private val scope: CoroutineScope,
    private val answer: suspend (id: String, choice: String) -> AnswerResult?,
) {
    private val given = mutableStateMapOf<String, Answering>()

    /** What the user answered the notification with this ID, or null if they haven't here. */
    operator fun get(id: String): Answering? = given[id]

    /** Why an answer wasn't taken, for one to a notification which isn't among [shown] and so has no card to say it. */
    fun failureApartFrom(shown: Set<String>): String? =
        given.entries
            .firstOrNull { (id, answering) -> id !in shown && answering.failure != null }
            ?.let { (_, answering) -> "\"${answering.choice}\" wasn't sent. ${answering.failure}" }

    /** Does nothing while an answer to the same one is on its way, or after the server took one. */
    fun give(id: String, choice: String) {
        if (given[id]?.failure == null && id in given) return
        given[id] = Answering(choice, failure = null)
        scope.launch {
            val failure =
                when (answer(id, choice)) {
                    // Whichever answer stands, the list has it.
                    AnswerResult.TAKEN,
                    AnswerResult.ANSWERED_BEFORE -> null
                    AnswerResult.GONE -> "It can no longer be answered"
                    null -> "No answer from the server, so try again"
                }
            given[id] = Answering(choice, failure)
        }
    }
}

/** Lasts for as long as this is part of the composition. */
@Composable
internal fun rememberAnswers(client: DeviClient): Answers {
    val scope = rememberCoroutineScope()
    return remember(client, scope) { Answers(scope, client.notifications::answer) }
}
