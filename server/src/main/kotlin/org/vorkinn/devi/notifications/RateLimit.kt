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
        val marks = allowed.getOrPut(sender) { ArrayDeque() }
        while (marks.isNotEmpty() && marks.first().elapsedNow() >= period) marks.removeFirst()
        if (marks.size >= max) return false
        marks += timeSource.markNow()
        return true
    }
}
