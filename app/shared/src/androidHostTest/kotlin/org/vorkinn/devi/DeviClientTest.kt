package org.vorkinn.devi

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class DeviClientTest {

    @Test
    fun `receives the pull requests from the server`() {
        val prs = listOf(pullRequest(1, "Add webhooks"))

        withServer(flowOf(prs)) { url ->
            val received = runBlocking {
                withTimeout(10.seconds) { DeviClient(url).gitHub.pullRequests().first() }
            }

            assertEquals(prs, received)
        }
    }
}
