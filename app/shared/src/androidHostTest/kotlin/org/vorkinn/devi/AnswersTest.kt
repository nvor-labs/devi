package org.vorkinn.devi

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.vorkinn.devi.notifications.AnswerResult

@OptIn(ExperimentalCoroutinesApi::class)
class AnswersTest {

    private val asked = mutableListOf<Pair<String, String>>()
    private var result = CompletableDeferred<AnswerResult?>()

    private fun kotlinx.coroutines.test.TestScope.answers() =
        Answers(backgroundScope) { id, choice ->
            asked += id to choice
            result.await()
        }

    @Test
    fun `an answer is on its way until the server has taken it, and stays given`() = runTest {
        val answers = answers()
        assertNull(answers["1"])

        answers.give("1", "Approve")
        runCurrent()

        assertEquals(Answering("Approve", failure = null), answers["1"])
        result.complete(AnswerResult.TAKEN)
        runCurrent()
        assertEquals(Answering("Approve", failure = null), answers["1"])
        assertEquals(listOf("1" to "Approve"), asked)
    }

    @Test
    fun `a second tap while one is on its way does nothing`() = runTest {
        val answers = answers()

        answers.give("1", "Approve")
        answers.give("1", "Deny")
        runCurrent()

        assertEquals(listOf("1" to "Approve"), asked)
    }

    @Test
    fun `one which is gone, or got no answer, says so and can be given again`() = runTest {
        val answers = answers()
        answers.give("1", "Approve")
        result.complete(AnswerResult.GONE)
        runCurrent()
        assertEquals(Answering("Approve", "It can no longer be answered"), answers["1"])

        result = CompletableDeferred<AnswerResult?>().apply { complete(null) }
        answers.give("1", "Deny")
        runCurrent()

        assertEquals(Answering("Deny", "No answer from the server, so try again"), answers["1"])
        assertEquals(2, asked.size)
    }

    @Test
    fun `an answer to one which has no card says so apart from the cards`() = runTest {
        val answers = answers()
        answers.give("1", "Approve")
        assertNull(answers.failureApartFrom(emptySet()))
        result.complete(AnswerResult.GONE)
        runCurrent()

        assertEquals("\"Approve\" wasn't sent. It can no longer be answered", answers.failureApartFrom(setOf("2")))
        assertNull(answers.failureApartFrom(setOf("1", "2")))
    }

    @Test
    fun `an earlier answer stands without a word, as the list shows it`() = runTest {
        val answers = answers()

        answers.give("1", "Deny")
        result.complete(AnswerResult.ANSWERED_BEFORE)
        runCurrent()

        assertNull(answers["1"]?.failure)
    }
}
