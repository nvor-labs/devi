package org.vorkinn.devi

import java.text.DateFormat
import java.util.Date
import kotlin.time.Instant

// Not java.time, which Android has only had since API level 26.
internal actual fun Instant.inLocalTime(): String =
    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(toEpochMilliseconds()))

internal actual fun Instant.inLocalDateAndTime(): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(toEpochMilliseconds()))
