package org.vorkinn.devi

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_restart
import org.jetbrains.compose.resources.painterResource
import org.vorkinn.devi.containers.Container

/** Offers to restart [container], and asks the user to confirm before doing so. */
@Composable
fun RestartButton(container: Container, enabled: Boolean, onRestart: () -> Unit, modifier: Modifier = Modifier) {
    var asking by remember { mutableStateOf(false) }

    FilledTonalIconButton(
        onClick = { asking = true },
        modifier = modifier,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors =
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        Icon(painterResource(Res.drawable.ic_restart), contentDescription = "Restart ${container.name}")
    }

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = false
                        onRestart()
                    }
                ) {
                    Text("Restart")
                }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancel") } },
            title = { Text("Restart ${container.name} on ${container.host}?") },
        )
    }
}
