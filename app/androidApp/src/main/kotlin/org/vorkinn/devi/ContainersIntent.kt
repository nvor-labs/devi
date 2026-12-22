package org.vorkinn.devi

import android.content.Context
import android.content.Intent
import org.vorkinn.devi.devices.DeviceEnvironment

private const val ENVIRONMENT = "org.vorkinn.devi.ENVIRONMENT"

/** Opens the app on the containers of the [DeviceEnvironment] with the name [environment], in place if it's running. */
internal fun containersIntent(context: Context, environment: String): Intent =
    Intent(context, MainActivity::class.java)
        .putExtra(ENVIRONMENT, environment)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

/** The environment whose containers a [containersIntent] opens. Null for any other intent. */
internal val Intent.containersOf: DeviceEnvironment?
    get() = getStringExtra(ENVIRONMENT)?.let { name -> DeviceEnvironment.entries.find { it.name == name } }
