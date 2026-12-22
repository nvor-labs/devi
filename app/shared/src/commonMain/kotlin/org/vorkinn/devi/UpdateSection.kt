package org.vorkinn.devi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.vorkinn.devi.devices.Device
import org.vorkinn.devi.devices.UpdateResult

/**
 * Has [device] check for an update, and says what came of the last time for as long as this is part of the composition.
 *
 * @param onCheckForUpdate has the tablet with an ID do so
 */
@Composable
internal fun UpdateSection(
    device: Device,
    onCheckForUpdate: suspend (id: String) -> UpdateResult,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateResult?>(null) }
    val check: () -> Unit = {
        checking = true
        result = null
        scope.launch {
            result = onCheckForUpdate(device.id)
            checking = false
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(check, Modifier.fillMaxWidth(), enabled = !checking, shape = MaterialTheme.shapes.medium) {
            Text(if (checking) "Checking for update…" else "Check for update")
        }
        result?.let {
            val color =
                if (it is UpdateResult.Refused) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            Text(it.inWords(), color = color, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun UpdateResult.inWords() =
    when (this) {
        UpdateResult.UpToDate -> "Up to date"
        is UpdateResult.Installing ->
            "Installing $version. The tablet restarts into it, unless someone there puts it off"
        is UpdateResult.Installed ->
            "$version is installed. The tablet restarts into it, unless someone there puts it off"
        UpdateResult.Started -> "The tablet is still checking, and installs what it finds"
        is UpdateResult.Refused -> reason
    }
