package org.vorkinn.devi

import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.vorkinn.devi.releases.StartResult

@OptIn(ExperimentalCoroutinesApi::class)
class StartsTest {

    @Test
    fun `a second tap before the dialog has gone sends nothing`() = runTest {
        val sent = mutableListOf<String>()
        val answer = CompletableDeferred<StartResult>()
        val starts =
            Starts(
                this,
                release = { _, _, _ -> error("Not a release") },
                promote = { _, tag ->
                    sent += tag
                    answer.await()
                },
            )

        repeat(2) { starts.promote(project(), "v1.43.0") }
        runCurrent()
        assertEquals(listOf("v1.43.0"), sent)

        answer.complete(StartResult.Refused("GitHub said no"))
        runCurrent()
        starts.promote(project(), "v1.43.0")
        runCurrent()
        assertEquals(listOf("v1.43.0", "v1.43.0"), sent)
    }
}
