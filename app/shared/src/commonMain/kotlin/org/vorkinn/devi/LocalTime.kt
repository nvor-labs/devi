package org.vorkinn.devi

import kotlin.time.Instant

/** The time of day, in the user's time zone and the way they write it. */
internal expect fun Instant.inLocalTime(): String

/** The date and the time of day, in the user's time zone and the way they write them. */
internal expect fun Instant.inLocalDateAndTime(): String
