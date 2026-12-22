package org.vorkinn.devi

import android.content.Context
import android.content.Intent
import org.vorkinn.devi.devices.DeviceEnvironment

private const val ENVIRONMENT = "org.vorkinn.devi.ENVIRONMENT"
private const val ALERTS = "org.vorkinn.devi.ALERTS"
private const val ANSWERED = "org.vorkinn.devi.ANSWERED"
private const val CHOICE = "org.vorkinn.devi.CHOICE"

/** Opens the app on the containers of the [DeviceEnvironment] with the name [environment], in place if it's running. */
internal fun containersIntent(context: Context, environment: String): Intent =
    appIntent(context).putExtra(ENVIRONMENT, environment)

/** Opens the app on its alerts, in place if it's running. */
internal fun alertsIntent(context: Context): Intent = appIntent(context).putExtra(ALERTS, true)

/** Opens the app on its alerts, and has it answer the notification with this [id] with [choice]. */
internal fun answerIntent(context: Context, id: String, choice: String): Intent =
    alertsIntent(context).putExtra(ANSWERED, id).putExtra(CHOICE, choice)

private fun appIntent(context: Context) =
    Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

/**
 * What a [containersIntent], an [alertsIntent] or an [answerIntent] opens. Null for any other intent. One which Android
 * has kept and starts the app with again, from the recent apps, no longer answers.
 */
internal val Intent.destination: Destination?
    get() {
        val environment =
            getStringExtra(ENVIRONMENT)?.let { name -> DeviceEnvironment.entries.find { it.name == name } }
        val answered = getStringExtra(ANSWERED)
        val choice = getStringExtra(CHOICE)
        val kept = flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        return when {
            environment != null -> Destination.Containers(environment)
            answered != null && choice != null && !kept -> Destination.Answer(answered, choice)
            getBooleanExtra(ALERTS, false) -> Destination.Alerts
            else -> null
        }
    }
