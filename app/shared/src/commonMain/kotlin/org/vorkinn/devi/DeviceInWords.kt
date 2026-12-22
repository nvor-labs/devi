package org.vorkinn.devi

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.DeviceEnvironment
import org.vorkinn.devi.devices.DeviceScreen
import org.vorkinn.devi.devices.DeviceTailscale

/** Tablets report every 15 minutes at the latest, so one which is this late has missed a report. */
private val OFFLINE_AFTER = 20.minutes

/** What to call the tablet. */
internal val Device.title
    get() = name ?: id

internal fun Device.isOnline(now: Instant) = now - receivedAt < OFFLINE_AFTER

/** When a tablet which isn't online last reported. */
internal fun Device.lastSeen(now: Instant) = receivedAt.lastSeen(now)

/** How long ago the tablet reported. */
internal fun Device.reportAge(now: Instant) = receivedAt.age(now)

/** This as when something last reported. Within a day, the time alone says which day it was. */
internal fun Instant.lastSeen(now: Instant): String {
    val time = if (now - this < 1.days) inLocalTime() else inLocalDateAndTime()
    return "Last seen $time"
}

/** How long ago this was, by a clock which may be somewhat behind the one it's from. */
internal fun Instant.age(now: Instant): String {
    val age = now - this
    return when {
        age < 1.minutes -> "just now"
        age < 1.hours -> "${age.inWholeMinutes} min ago"
        age < 1.days -> "${age.inWholeHours} h ago"
        else -> "${age.inWholeDays} d ago"
    }
}

/** In its two largest units. */
internal fun Duration.inWords(): String = toComponents { days, hours, minutes, _, _ ->
    when {
        days > 0 -> "$days d $hours h"
        hours > 0 -> "$hours h $minutes min"
        else -> "$minutes min"
    }
}

internal fun DeviceEnvironment.inWords() =
    when (this) {
        DeviceEnvironment.PRODUCTION -> "Production"
        DeviceEnvironment.DEV -> "Dev"
    }

internal fun DeviceScreen.inWords() =
    when (this) {
        DeviceScreen.AWAKE -> "Awake"
        DeviceScreen.DIMMED -> "Dimmed"
        DeviceScreen.ASLEEP -> "Asleep"
        DeviceScreen.UNKNOWN -> "Unknown"
    }

internal fun DeviceTailscale.inWords() =
    when (this) {
        DeviceTailscale.OFF -> "Off"
        DeviceTailscale.NOT_JOINED -> "Not joined"
        DeviceTailscale.WAITING -> "Waiting"
        DeviceTailscale.JOINED -> "Joined"
        DeviceTailscale.UNKNOWN -> "Unknown"
    }
