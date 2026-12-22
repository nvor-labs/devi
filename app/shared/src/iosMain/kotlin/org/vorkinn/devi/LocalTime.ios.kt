package org.vorkinn.devi

import kotlin.time.Instant
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.NSDateFormatterStyle
import platform.Foundation.dateWithTimeIntervalSince1970

private const val MILLIS_PER_SECOND = 1000.0

internal actual fun Instant.inLocalTime(): String = format(NSDateFormatterNoStyle)

internal actual fun Instant.inLocalDateAndTime(): String = format(NSDateFormatterMediumStyle)

private fun Instant.format(dateStyle: NSDateFormatterStyle): String {
    val formatter = NSDateFormatter()
    formatter.dateStyle = dateStyle
    formatter.timeStyle = NSDateFormatterShortStyle
    return formatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(toEpochMilliseconds() / MILLIS_PER_SECOND))
}
