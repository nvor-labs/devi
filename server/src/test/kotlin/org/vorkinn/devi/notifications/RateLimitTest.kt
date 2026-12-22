package org.vorkinn.devi.notifications

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class RateLimitTest {

    private val time = TestTimeSource()
    private val limit = RateLimit(2, 1.minutes, time)

    @Test
    fun `allows so many, and more once the first is old enough`() {
        assertTrue(limit.allows("sonarr"))
        time += 30.seconds
        assertTrue(limit.allows("sonarr"))
        assertFalse(limit.allows("sonarr"))

        time += 30.seconds

        assertTrue(limit.allows("sonarr"))
        assertFalse(limit.allows("sonarr"))
    }

    @Test
    fun `each sender has a limit of its own`() {
        repeat(3) { limit.allows("sonarr") }

        assertTrue(limit.allows("beszel"))
    }
}
