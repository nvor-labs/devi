package org.vorkinn.devi.devices

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * What `kiosk-update check` prints on a tablet.
 *
 * @param result what the tablet can do about [latest]
 * @param latest the version on its channel, such as `v2.139.0-beta+` and a commit, or null if it doesn't know
 */
@Serializable private data class UpdateReport(val result: String, val latest: String? = null)

private val json = Json { ignoreUnknownKeys = true }

/** What a [report] means for the update which the tablet has started. */
internal fun updateResult(report: String): UpdateResult {
    val (result, latest) =
        try {
            json.decodeFromString<UpdateReport>(report)
        } catch (_: SerializationException) {
            // The check failed or took too long.
            return UpdateResult.Started
        }
    val version = latest?.substringBefore('+')
    return when (result) {
        "up-to-date" -> UpdateResult.UpToDate
        "available" if version != null -> UpdateResult.Installing(version)
        "installed" if version != null -> UpdateResult.Installed(version)
        "failed" if version != null ->
            UpdateResult.Refused("$version failed on this tablet before, so it isn't installed again")
        "none" -> UpdateResult.Refused("There is no version on this tablet's channel yet")
        "unreachable" -> UpdateResult.Refused("The tablet couldn't reach the updates on GitHub")
        else -> UpdateResult.Started
    }
}
