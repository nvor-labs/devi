package org.vorkinn.devi

import android.content.Context
import android.content.Intent
import org.vorkinn.devi.devices.DeviceEnvironment

private const val ENVIRONMENT = "org.vorkinn.devi.ENVIRONMENT"
private const val ALERTS = "org.vorkinn.devi.ALERTS"

/** Opens the app on the containers of the [DeviceEnvironment] with the name [environment], in place if it's running. */
internal fun containersIntent(context: Context, environment: String): Intent =
    appIntent(context).putExtra(ENVIRONMENT, environment)

/** Opens the app on its alerts, in place if it's running. */
internal fun alertsIntent(context: Context): Intent = appIntent(context).putExtra(ALERTS, true)

private fun appIntent(context: Context) =
    Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

/** What a [containersIntent] or an [alertsIntent] opens. Null for any other intent. */
internal val Intent.destination: Destination?
    get() {
        val environment =
            getStringExtra(ENVIRONMENT)?.let { name -> DeviceEnvironment.entries.find { it.name == name } }
        return when {
            environment != null -> Destination.Containers(environment)
            getBooleanExtra(ALERTS, false) -> Destination.Alerts
            else -> null
        }
    }
