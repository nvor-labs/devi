package org.vorkinn.devi.notifications

import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Allows each sender at most [max] notifications in any [period]. */
class RateLimit(
    private val max: Int,
    private val period: Duration,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    /** When each sender's latest ones were, oldest first. */
    private val allowed = mutableMapOf<String, ArrayDeque<TimeMark>>()

    /** Whether [sender] may send another now, which then counts. */
    @Synchronized
    fun allows(sender: String): Boolean {
        allowed.values.forEach { marks ->
            while (marks.isNotEmpty() && marks.first().elapsedNow() >= period) marks.removeFirst()
        }
        // Anyone can make up a name, so don't remember those which have gone quiet.
        allowed.values.removeAll { it.isEmpty() }
        val marks = allowed.getOrPut(sender) { ArrayDeque() }
        if (marks.size >= max) return false
        marks += timeSource.markNow()
        return true
    }
}
