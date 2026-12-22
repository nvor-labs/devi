package org.vorkinn.devi

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import devi.app.shared.generated.resources.Res
import devi.app.shared.generated.resources.ic_logs
import org.jetbrains.compose.resources.painterResource
import org.vorkinn.devi.containers.Container

/** Opens what [container] logged in the last hour, in VictoriaLogs' own UI in the browser. */
@Composable
fun LogsButton(container: Container, modifier: Modifier = Modifier) {
    val browser = LocalUriHandler.current
    IconButton(onClick = { browser.openUri(container.logsUrl()) }, modifier) {
        Icon(painterResource(Res.drawable.ic_logs), contentDescription = "Logs of ${container.name}")
    }
}
