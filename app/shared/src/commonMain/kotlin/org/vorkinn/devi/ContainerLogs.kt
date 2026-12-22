package org.vorkinn.devi

import org.vorkinn.devi.containers.Container
import org.vorkinn.devi.devices.DeviceEnvironment

/** The characters which mean nothing in a URL, so they go into one as they are. */
private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
private const val BYTE = 0xFF
private const val HEX = 16

/**
 * The page of VictoriaLogs' own UI, in the container's environment, with what it logged in the last hour.
 *
 * It finds the logs by the container's name alone, which Docker gives them as their `service` where the container's log
 * tag is its name. The UI reads the query and the time range from behind the `#`.
 */
internal fun Container.logsUrl(): String {
    val host =
        when (environment) {
            DeviceEnvironment.PRODUCTION -> "logs.countdown.run"
            DeviceEnvironment.DEV -> "logs.countdown.build"
        }
    // Escaped, so that no name ends the quotes early.
    val service = name.replace("\\", "\\\\").replace("\"", "\\\"")
    val query = percentEncode("""{service="$service"}""")
    return "https://$host/select/vmui/#/?query=$query&g0.range_input=1h&g0.relative_time=last_1_hour"
}

/** [text] for a URL's query, as UTF-8. */
private fun percentEncode(text: String) =
    text.encodeToByteArray().joinToString("") { byte ->
        val code = byte.toInt() and BYTE
        val char = code.toChar()
        if (char in UNRESERVED) char.toString() else "%" + code.toString(HEX).uppercase().padStart(2, '0')
    }
